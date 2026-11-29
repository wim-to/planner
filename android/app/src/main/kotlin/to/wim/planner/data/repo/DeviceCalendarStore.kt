package to.wim.planner.data.repo

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.DeviceCalendar
import to.wim.planner.data.model.DeviceCalendars
import to.wim.planner.data.model.DeviceEventRow
import java.time.ZoneId

/**
 * Reads the phone's calendars through Android's Calendar Provider (READ_CALENDAR only: Planner
 * never writes there, so nothing can clash with what Google syncs). Off until the user turns on
 * "Calendars on this phone" and allows the permission.
 */
class DeviceCalendarStore(private val context: Context, private val prefs: DevicePrefs) : DeviceCalendarSource {
    fun allowed(): Boolean = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    suspend fun on(): Boolean = prefs.get(KEY) == "1" && allowed()

    suspend fun setOn(on: Boolean) = prefs.set(KEY, if (on) "1" else null)

    override suspend fun calendars(): List<DeviceCalendar> {
        if (!on()) return emptyList()
        return withContext(Dispatchers.IO) {
            val cols = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.CALENDAR_COLOR,
                CalendarContract.Calendars.OWNER_ACCOUNT,
                CalendarContract.Calendars._SYNC_ID,
            )
            val out = mutableListOf<DeviceCalendar>()
            runCatching {
                context.contentResolver.query(
                    CalendarContract.Calendars.CONTENT_URI, cols,
                    "${CalendarContract.Calendars.VISIBLE} = 1", null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val type = c.str(2).orEmpty()
                        val account = c.str(1).orEmpty()
                        val name = c.str(3).orEmpty()
                        out += DeviceCalendar(
                            id = DeviceCalendars.idOf(type, account, name),
                            localId = c.getLong(0),
                            name = name.ifBlank { account },
                            color = DeviceCalendars.hex(if (c.isNull(4)) null else c.getInt(4)),
                            googleIds = DeviceCalendars.googleIds(type, c.str(6), c.str(5)),
                        )
                    }
                }
            }
            out.distinctBy { it.id }
        }
    }

    override suspend fun events(calendar: DeviceCalendar, asCalendarId: String, from: Long, to: Long, zone: ZoneId): List<CalEvent> {
        if (!on()) return emptyList()
        return withContext(Dispatchers.IO) {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                ContentUris.appendId(it, from)
                ContentUris.appendId(it, to)
            }.build()
            val cols = arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.AVAILABILITY,
                CalendarContract.Instances.SELF_ATTENDEE_STATUS,
                CalendarContract.Instances.UID_2445,
                CalendarContract.Instances.RRULE,
                CalendarContract.Instances.STATUS,
            )
            val out = mutableListOf<CalEvent>()
            runCatching {
                context.contentResolver.query(
                    uri, cols, "${CalendarContract.Instances.CALENDAR_ID} = ?", arrayOf(calendar.localId.toString()), null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        if (!c.isNull(11) && c.getInt(11) == CalendarContract.Events.STATUS_CANCELED) continue
                        val row = DeviceEventRow(
                            eventId = c.getLong(0),
                            title = c.str(1).orEmpty(),
                            description = c.str(2).orEmpty(),
                            location = c.str(3).orEmpty(),
                            begin = c.getLong(4),
                            end = c.getLong(5),
                            allDay = c.getInt(6) == 1,
                            free = !c.isNull(7) && c.getInt(7) == CalendarContract.Events.AVAILABILITY_FREE,
                            declined = !c.isNull(8) && c.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
                            uid = c.str(9)?.takeIf { it.isNotBlank() },
                            recurring = !c.str(10).isNullOrBlank(),
                        )
                        out += DeviceCalendars.event(row, asCalendarId, zone)
                    }
                }
            }
            out
        }
    }

    private fun Cursor.str(i: Int): String? = if (isNull(i)) null else getString(i)

    companion object {
        private const val KEY = "device_calendars"
    }
}

package to.wim.planner.data.model

/** Rules of the event screen that don't need Android (Windows and the website: Panels.jsx). */
object EventForm {
    /**
     * Whether Opslaan / Maken can be pressed: a new event once the form is valid, an existing one
     * only once something differs from how the screen opened (greyed out before).
     */
    fun canSave(isNew: Boolean, valid: Boolean, changed: Boolean): Boolean = valid && (isNew || changed)

    /** What follows a sent Ja / Nee / Misschien: the rest of the form is saved with it, or the screen closes. */
    enum class AfterAnswer { SAVE, CLOSE }

    fun afterAnswer(sent: Boolean, changed: Boolean): AfterAnswer? = when {
        !sent -> null
        changed -> AfterAnswer.SAVE
        else -> AfterAnswer.CLOSE
    }
}

package to.wim.planner.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The welcome screen offers both ways in: Android's account window, which lists only the accounts
 * on the phone, and the browser for any other Google account.
 */
class SignInRuleTest {
    @Test
    fun `the welcome screen has the account window and the browser sign-in`() {
        val source = File("src/main/kotlin/to/wim/planner/ui/onboarding/Onboarding.kt").readText()
        val welcome = source.substringAfter("when (current) {").substringBefore("\n                    1 -> {")
        val oneTap = welcome.indexOf("Button(onClick = signIn.start")
        val browser = welcome.indexOf("TextButton(onClick = { onSignIn(Service.GOOGLE) }")
        assertTrue("one-tap sign-in", oneTap >= 0 && "R.string.onboarding_google)" in welcome)
        assertTrue("browser sign-in under it", browser > oneTap && "R.string.onboarding_other_google)" in welcome)
    }
}

package ru.itmo.nemat.weezzy.profile

import ru.itmo.nemat.weezzy.onboarding.WizardStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ProfileInputTest {

    @Test
    fun telegramIsNormalizedToUsername() {
        assertEquals("itmo_student", ProfileInput.normalizeTelegram("@itmo_student"))
        assertEquals("itmo_student", ProfileInput.normalizeTelegram(" https://t.me/itmo_student/ "))
        assertEquals("itmo_student", ProfileInput.normalizeTelegram("t.me/itmo_student"))
        assertEquals("itmo_student", ProfileInput.normalizeTelegram("itmo_student"))
    }

    @Test
    fun telegramValidation() {
        assertNull(ProfileInput.telegramError("@itmo_student"))
        assertNotNull(ProfileInput.telegramError(""))
        assertNotNull(ProfileInput.telegramError("@abc"))
        assertNotNull(ProfileInput.telegramError("имя_на_русском"))
        assertNotNull(ProfileInput.telegramError("x".repeat(33)))
    }

    @Test
    fun usernameFollowsBackendRules() {
        assertEquals("Nemat_1", ProfileInput.normalizeUsername(" @Nemat_1 "))
        assertNull(ProfileInput.usernameError("abc"))
        assertNull(ProfileInput.usernameError("x".repeat(20)))
        assertNotNull(ProfileInput.usernameError(""))
        assertNotNull(ProfileInput.usernameError("ab"))
        assertNotNull(ProfileInput.usernameError("x".repeat(21)))
        assertNotNull(ProfileInput.usernameError("ник_ник"))
        assertNotNull(ProfileInput.usernameError("a-b-c"))
    }

    @Test
    fun headerShowsUsernameAboveStudyLine() {
        val profile = ProfileResponse(id = "p1", displayName = "Саша", username = "sasha", course = 2)
        assertEquals("@sasha\n2 курс", profile.headerSubtitle())
        assertEquals("2 курс", profile.copy(username = null).headerSubtitle())
        assertNull(profile.copy(username = null, course = null).headerSubtitle())
    }

    @Test
    fun requiredTextRespectsBackendLimits() {
        assertNotNull(ProfileInput.requiredTextError("   ", ProfileInput.BIO_MAX, "empty"))
        assertNull(ProfileInput.requiredTextError("x".repeat(500), ProfileInput.BIO_MAX, "empty"))
        assertNotNull(ProfileInput.requiredTextError("x".repeat(501), ProfileInput.BIO_MAX, "empty"))
    }

    @Test
    fun wizardStartsFromFirstMissingStep() {
        assertEquals(WizardStep.DETAILS, WizardStep.firstMissing(OnboardingResponse()))
        assertEquals(
            WizardStep.PHOTOS,
            WizardStep.firstMissing(
                status(OnboardingStep.GOALS, OnboardingStep.PHOTOS, OnboardingStep.ACTIVATION)
            ),
        )
        assertEquals(
            WizardStep.ACTIVATION,
            WizardStep.firstMissing(status(OnboardingStep.ACTIVATION)),
        )
    }

    private fun status(vararg missing: OnboardingStep) = OnboardingResponse(
        profileId = "p1",
        profileStatus = ProfileStatus.DRAFT,
        missingSteps = missing.toList(),
    )
}

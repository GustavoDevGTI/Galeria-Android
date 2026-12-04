package com.galeria.android

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withHint
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.rule.GrantPermissionRule
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
class MainActivitySmokeTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )

    @Before
    fun preventExternalSettingsRedirect() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("gallery_albums", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("initial_all_files_requested", true)
            .putBoolean("all_files_prompted", true)
            .commit()
    }

    @Test
    fun mainScreenOpensWithSearchAvailable() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withHint("Pesquisar pastas")).check(matches(isDisplayed()))
        }
    }

    @Test
    fun createFolderOpensOneCenteredWindowWithStorageFoldersAndName() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withContentDescription(R.string.action_menu)).perform(click())
            onView(withText("Criar nova pasta")).perform(clickClickableAncestor())
            // One simple window: the name first, then where it goes and the folders there.
            // With no card in the device there is no storage choice to make.
            waitForView {
                onView(withText("Salvar em")).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText("Armazenamento interno")).inRoot(isDialog()).check(matches(withTagValue(org.hamcrest.Matchers.equalTo<Any>("folder_creation_path"))))
                onView(withText("Cartão SD")).inRoot(isDialog()).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
                onView(withHint("Nome da pasta")).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText("Criar")).inRoot(isDialog()).check(matches(isDisplayed()))
            }
            // Opening a folder from the list goes inside it, and the path follows.
            onView(withText("DCIM")).inRoot(isDialog()).perform(click())
            waitForView { onView(withText("Armazenamento interno › DCIM")).inRoot(isDialog()).check(matches(withTagValue(org.hamcrest.Matchers.equalTo<Any>("folder_creation_path")))) }
            onView(withText("Cancelar")).inRoot(isDialog()).perform(click())
        }
    }

    @Test
    fun mainMenuCanRevealHiddenTrashWithoutShowingAnEmptyAlbum() {
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences(Ui.PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getBoolean(VirtualAlbumRules.SHOW_HIDDEN_TRASH_PREF, false)
        prefs.edit().putBoolean(VirtualAlbumRules.SHOW_HIDDEN_TRASH_PREF, false).commit()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withContentDescription(R.string.action_menu)).perform(click())
                onView(withText(R.string.trash_show_hidden)).perform(clickClickableAncestor())
                onView(withContentDescription(R.string.action_menu)).perform(click())
                onView(withText(R.string.trash_hide_hidden)).check(matches(isDisplayed()))
            }
        } finally {
            prefs.edit().putBoolean(VirtualAlbumRules.SHOW_HIDDEN_TRASH_PREF, previous).commit()
        }
    }

    private fun waitForView(assertion: () -> Unit) {
        val deadline = System.currentTimeMillis() + 10_000L
        var lastFailure: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                assertion()
                return
            } catch (failure: Throwable) {
                lastFailure = failure
                Thread.sleep(100L)
            }
        }
        throw AssertionError("Submenu de criação de pasta não exibido.", lastFailure)
    }
}

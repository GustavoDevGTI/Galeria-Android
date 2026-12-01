package com.galeria.android

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isClickable
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import org.hamcrest.Matchers.`is`
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.rule.GrantPermissionRule
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
class ImageMenuInstrumentedTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO
    )

    @Test
    fun imageMenuShowsToolsRenamesAndStartsPresentation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val suffix = System.currentTimeMillis()
        val albumPath = "Pictures/GaleriaImageMenuTest-$suffix/"
        val firstUri = insertImage(context, albumPath, "menu-first-$suffix.png")
        val secondName = "menu-second-$suffix.png"
        val secondUri = insertImage(context, albumPath, secondName)
        MediaStoreRepository.invalidateCache()
        val albumItems = MediaStoreRepository.loadMediaForAlbum(context, albumPath)
        assertTrue(albumItems.any { it.name == "menu-first-$suffix.png" })
        assertTrue(albumItems.any { it.name == secondName })

        try {
            val intent = ViewerLaunch.internal(context, Intent(context, DetailActivity::class.java)).apply {
                putExtra("uri", firstUri.toString())
                putExtra("name", "menu-first-$suffix.png")
                putExtra("mime", "image/png")
                putExtra("path", albumPath)
                putExtra("album_key", albumPath)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            ActivityScenario.launch<DetailActivity>(intent).use {
                // The old three-dot options are icons in the bottom bar's Menu.
                onView(withContentDescription(R.string.action_more_options)).check(doesNotExist())
                onView(withContentDescription(R.string.action_viewer_menu)).perform(clickClickableAncestor())
                waitUntilDisplayed(ViewerMenuRules.RENAME)
                onView(withText(ViewerMenuRules.OPEN_WITH)).check(matches(isDisplayed()))
                // Reading the text sits where the three dots were.
                onView(withTagValue(`is`("ocr_text_action"))).check(matches(isDisplayed()))
                // The panel grows out of the Menu button: wait for it to settle instead of scrolling mid-animation.
                waitUntilDisplayed(ViewerMenuRules.PRESENTATION)
                onView(withText(ViewerMenuRules.ENABLE_LOOP)).check(doesNotExist())
                onView(withText(ViewerMenuRules.SHOW_ON_MAP)).check(doesNotExist())
                androidx.test.espresso.Espresso.pressBack()

                // "Informações" is one of the photo's four shortcuts.
                onView(withTagValue(`is`("viewer_information"))).perform(clickClickableAncestor())
                waitUntilDisplayedInDialog("Informações da imagem")
                onView(withText("Resolução")).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText("1 × 1")).inRoot(isDialog()).check(matches(isDisplayed()))
                onView(withText("Fechar")).inRoot(isDialog()).perform(clickClickableAncestor())

                onView(withContentDescription(R.string.action_viewer_menu)).perform(clickClickableAncestor())
                waitUntilDisplayed(ViewerMenuRules.RENAME)
                onView(withText(ViewerMenuRules.RENAME)).perform(clickClickableAncestor())
                waitUntilDisplayedInDialog("Renomear imagem")
                onView(isAssignableFrom(EditText::class.java))
                    .inRoot(isDialog())
                    .perform(replaceText("imagem-renomeada"), closeSoftKeyboard())
                onView(allOf(withText("Renomear"), isClickable())).inRoot(isDialog()).perform(clickClickableAncestor())
                waitUntilDisplayed("imagem-renomeada.png")

                onView(withContentDescription(R.string.action_viewer_menu)).perform(clickClickableAncestor())
                waitUntilDisplayed(ViewerMenuRules.PRESENTATION)
                onView(withText(ViewerMenuRules.PRESENTATION)).perform(clickClickableAncestor())
                waitUntilTitleChanges(secondName)
            }
        } finally {
            context.contentResolver.delete(firstUri, null, null)
            context.contentResolver.delete(secondUri, null, null)
            MediaStoreRepository.invalidateCache()
        }
    }

    private fun insertImage(context: Context, albumPath: String, name: String): Uri {
        val resolver = context.contentResolver
        val uri = resolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, albumPath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        )
        assertNotNull(uri)
        val mediaUri = requireNotNull(uri)
        resolver.openOutputStream(mediaUri)?.use { it.write(ONE_PIXEL_PNG) }
        resolver.update(
            mediaUri,
            ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
            null,
            null
        )
        return mediaUri
    }

    private fun waitUntilDisplayed(text: String) {
        val deadline = System.currentTimeMillis() + 10_000L
        var lastFailure: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withText(text)).check(matches(isDisplayed()))
                return
            } catch (failure: Throwable) {
                lastFailure = failure
                Thread.sleep(100L)
            }
        }
        throw AssertionError("Texto não exibido: $text", lastFailure)
    }

    private fun waitUntilTitleChanges(text: String) {
        val deadline = System.currentTimeMillis() + 10_000L
        var lastFailure: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                // Presentation intentionally hides the HUD; its title still tracks the active image.
                onView(withText(text)).check(matches(withText(text)))
                return
            } catch (failure: Throwable) {
                lastFailure = failure
                Thread.sleep(100L)
            }
        }
        throw AssertionError("A apresentação não avançou para $text", lastFailure)
    }

    private fun waitUntilDisplayedInDialog(text: String) {
        val deadline = System.currentTimeMillis() + 10_000L
        var lastFailure: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withText(text)).inRoot(isDialog()).check(matches(isDisplayed()))
                return
            } catch (failure: Throwable) {
                lastFailure = failure
                Thread.sleep(100L)
            }
        }
        throw AssertionError("Texto não exibido no diálogo: $text", lastFailure)
    }

    private companion object {
        val ONE_PIXEL_PNG = android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
            android.util.Base64.DEFAULT
        )
    }
}

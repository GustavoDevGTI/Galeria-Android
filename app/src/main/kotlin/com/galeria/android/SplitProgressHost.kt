package com.galeria.android

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/**
 * "Separar" on a screen: starts the separation in the background, shows only a progress bar with
 * "Segundo plano" to hide it (the notification keeps showing the progress), and finishes what
 * Android has to confirm once the work is done.
 */
internal class SplitProgressHost(
    private val activity: Activity,
    private val restoreRequest: Int,
    private val trashRequest: Int,
    private val onFinished: (List<Uri>) -> Unit
) {
    private var overlay: FrameLayout? = null
    private var bar: ProgressBar? = null
    private var percentView: TextView? = null
    /** The user sent this run to the background: the bar stays hidden until it ends. */
    private var hidden = false
    private var attached = false
    private var finishing: MediaSplitJobs.Outcome? = null
    private val listener: (MediaSplitJobs.State) -> Unit = ::render

    val isShowingProgress: Boolean get() = overlay != null

    fun start(joined: List<Uri>) {
        if (joined.isEmpty()) return
        if (MediaSplitJobs.state is MediaSplitJobs.State.Running) {
            hidden = false
            render(MediaSplitJobs.state)
            return
        }
        hidden = false
        if (!MediaSplitJobs.start(activity.applicationContext, joined)) return
        Haptics.perform(activity, Haptics.Effect.CONFIRM)
    }

    /** Call from onStart: shows the progress of a run still going and finishes one that ended. */
    fun attach() {
        if (attached) return
        attached = true
        MediaSplitJobs.observe(listener)
    }

    /** Call from onStop. */
    fun detach() {
        if (!attached) return
        attached = false
        MediaSplitJobs.stopObserving(listener)
        removeOverlay()
    }

    private fun render(state: MediaSplitJobs.State) {
        if (!attached || activity.isFinishing || activity.isDestroyed) return
        when (state) {
            is MediaSplitJobs.State.Running -> if (!hidden) showProgress(state.progress)
            is MediaSplitJobs.State.Done -> {
                removeOverlay()
                hidden = false
                if (finishing == null) {
                    MediaSplitJobs.acknowledge()
                    finishing = state.outcome
                    askRestore()
                }
            }
            is MediaSplitJobs.State.Failed -> {
                removeOverlay()
                hidden = false
                MediaSplitJobs.acknowledge()
                Ui.toast(activity, activity.getString(R.string.separate_failed))
            }
            MediaSplitJobs.State.Cancelled -> {
                removeOverlay()
                hidden = false
                MediaSplitJobs.acknowledge()
            }
            MediaSplitJobs.State.Idle -> removeOverlay()
        }
    }

    /** Originals in the Trash that Android returns only with the user's yes. */
    private fun askRestore() {
        val outcome = finishing ?: return
        if (outcome.restoreConsent.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (askSystem(MediaStore.createTrashRequest(activity.contentResolver, outcome.restoreConsent, false), restoreRequest)) return
        }
        trashJoined()
    }

    /** The joined videos go to the Trash: they are not lost, even with the Trash off. */
    private fun trashJoined() {
        val outcome = finishing ?: return
        val left = outcome.pendingTrash.filterNot { MediaSplitter.trashJoined(activity, it) }
        if (left.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && left.all { it.scheme == "content" }) {
            if (askSystem(MediaStore.createTrashRequest(activity.contentResolver, left, true), trashRequest)) return
        }
        finish(true)
    }

    private fun askSystem(request: android.app.PendingIntent, code: Int): Boolean = try {
        activity.startIntentSenderForResult(request.intentSender, code, null, 0, 0, 0)
        true
    } catch (_: Exception) {
        false
    }

    /** True when [requestCode] was one of the confirmations this host asked for. */
    fun onActivityResult(requestCode: Int, granted: Boolean): Boolean {
        when (requestCode) {
            restoreRequest -> if (granted) trashJoined() else finish(false)
            trashRequest -> finish(granted)
            else -> return false
        }
        return true
    }

    private fun finish(completed: Boolean) {
        val outcome = finishing ?: return
        finishing = null
        val message = when {
            !completed -> R.string.separate_cancelled
            outcome.separated.isEmpty() -> R.string.separate_failed
            else -> R.string.separated
        }
        Ui.toast(activity, activity.getString(message))
        if (completed && outcome.separated.isNotEmpty()) onFinished(outcome.separated)
    }

    private fun showProgress(percent: Int) {
        if (overlay == null) buildOverlay()
        bar?.isIndeterminate = percent <= 0
        bar?.progress = percent
        percentView?.text = activity.getString(R.string.separate_progress, percent)
    }

    private fun buildOverlay() {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val context = activity
        val frame = FrameLayout(context).apply {
            tag = TAG
            isClickable = true
            setBackgroundColor(0x59000000)
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = "split_progress_card"
            background = Ui.rounded(Ui.menuSurface(context), 18, context, Ui.menuBorder(context), 1)
            elevation = Ui.dp(context, 12).toFloat()
            Ui.setPadding(this, 20, 18, 12, 8)
        }
        card.addView(TextView(context).apply {
            text = context.getString(R.string.separate_running)
            textSize = 17f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Ui.menuText(context))
        })
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            tag = "split_progress_bar"
            max = 100
            isIndeterminate = true
            progressTintList = ColorStateList.valueOf(Ui.accent(context))
            indeterminateTintList = ColorStateList.valueOf(Ui.accent(context))
        }
        card.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 18)).apply {
            topMargin = Ui.dp(context, 14)
            marginEnd = Ui.dp(context, 8)
        })
        val percent = TextView(context).apply {
            textSize = 13f
            setTextColor(Ui.muted(context))
        }
        card.addView(percent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Ui.dp(context, 4)
        })
        val background = TextView(context).apply {
            tag = "split_background"
            text = context.getString(R.string.join_background)
            textSize = 15f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = Ui.dp(context, 48)
            Ui.setPadding(this, 14, 0, 14, 0)
            setTextColor(Ui.accent(context).takeIf { ThemeToneRules.contrastRatio(it, Ui.menuSurface(context)) >= 4.5 }
                ?: Ui.menuText(context))
            background = android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf((Ui.menuText(context) and 0x00FFFFFF) or 0x22000000), null,
                Ui.rounded(android.graphics.Color.WHITE, 10, context))
            setOnClickListener {
                Haptics.perform(this, Haptics.Effect.TAP)
                hidden = true
                removeOverlay()
            }
        }
        card.addView(background, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = Ui.dp(context, 8)
        })
        val metrics = context.resources.displayMetrics
        frame.addView(card, FrameLayout.LayoutParams(
            minOf(Ui.dp(context, 360), (metrics.widthPixels * 0.86f).toInt()), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(frame, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        Motion.enter(card, Motion.MODAL_SCALE, Motion.MODAL_MS)
        overlay = frame
        bar = progress
        percentView = percent
    }

    private fun removeOverlay() {
        val frame = overlay ?: return
        overlay = null
        bar = null
        percentView = null
        (frame.parent as? ViewGroup)?.removeView(frame)
    }

    companion object {
        const val TAG = "split_progress"
    }
}

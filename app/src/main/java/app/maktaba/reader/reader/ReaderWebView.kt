package app.maktaba.reader.reader

import android.annotation.SuppressLint
import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.webkit.WebView
import kotlin.math.abs

/**
 * A WebView that reports taps and horizontal swipes to the app, because the page
 * itself has no gestures. Taps land in thirds: left, middle, right. Which third
 * turns which way is decided in the page, where the book's direction is known.
 */
@SuppressLint("ViewConstructor")
class ReaderWebView(context: Context) : WebView(context) {

    var onTapZone: ((Int) -> Unit)? = null
    var onSwipe: ((Int) -> Unit)? = null

    /**
     * «تظليل» and «ملاحظة», added to the selection menu Android already shows for a WebView. The
     * app does not take the platform's menu away: copy, paste and select all stay where they were,
     * and the two words of ours sit beside them.
     */
    var onSelectionAction: ((Boolean) -> Unit)? = null

    private var selectionMode: ActionMode? = null

    fun finishSelection() {
        selectionMode?.finish()
        selectionMode = null
    }

    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(wrap(callback), type)

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(wrap(callback))

    // Some versions start the mode on the child rather than on the view itself; the same wrapper
    // goes in either way, so whichever path Android takes, the two words are in the menu.
    override fun startActionModeForChild(
        originalView: android.view.View,
        callback: ActionMode.Callback?,
    ): ActionMode? = super.startActionModeForChild(originalView, wrap(callback))

    override fun startActionModeForChild(
        originalView: android.view.View,
        callback: ActionMode.Callback?,
        type: Int,
    ): ActionMode? = super.startActionModeForChild(originalView, wrap(callback), type)

    private fun wrap(callback: ActionMode.Callback?): ActionMode.Callback? =
        when (callback) {
            null -> null
            is SelectionCallback -> callback
            else -> SelectionCallback(callback)
        }

    private inner class SelectionCallback(
        private val inner: ActionMode.Callback,
    ) : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val made = inner.onCreateActionMode(mode, menu)
            menu.add(Menu.NONE, MARK_ITEM, 0, "تظليل")
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            menu.add(Menu.NONE, NOTE_ITEM, 1, "ملاحظة")
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
            selectionMode = mode
            return made
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean =
            inner.onPrepareActionMode(mode, menu)

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean = when (item.itemId) {
            // The menu stays up until the page has answered with the words he selected: finishing
            // it first would drop the selection before it could be read.
            MARK_ITEM -> {
                onSelectionAction?.invoke(false)
                true
            }
            NOTE_ITEM -> {
                onSelectionAction?.invoke(true)
                true
            }
            else -> inner.onActionItemClicked(mode, item)
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            if (selectionMode === mode) selectionMode = null
            inner.onDestroyActionMode(mode)
        }
    }

    private companion object {
        const val MARK_ITEM = 0x4D4B01
        const val NOTE_ITEM = 0x4D4B02
    }

    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var swiped = false
    private val density = resources.displayMetrics.density

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downAt = event.eventTime
                swiped = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!swiped && abs(dx) > 48 * density && abs(dx) > abs(dy) * 1.4f) swiped = true
            }
            MotionEvent.ACTION_UP -> {
                if (swiped) {
                    onSwipe?.invoke(if (event.x < downX) -1 else 1)
                    return true
                }
                val held = event.eventTime - downAt
                val moved = abs(event.x - downX) + abs(event.y - downY)
                if (held < 350 && moved < 24 * density && width > 0) {
                    val zone = when {
                        event.x < width / 3f -> 0
                        event.x > width * 2f / 3f -> 2
                        else -> 1
                    }
                    onTapZone?.invoke(zone)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> swiped = false
        }
        return super.onTouchEvent(event)
    }
}

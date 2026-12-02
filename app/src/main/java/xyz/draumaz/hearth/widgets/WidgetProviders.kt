package xyz.draumaz.hearth.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import xyz.draumaz.hearth.HearthApp

/** The home screen controls widget; [HomeWidgets] draws it and runs its taps. */
class ControlsWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TAP) {
            val id = intent.getStringExtra(EXTRA_ENTITY) ?: return
            widgets(context).handle(goAsync()) { tap(id) }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        widgets(context).handle(goAsync()) { updateControls(ids) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // Resized: the buttons are laid out again for the new shape.
        widgets(context).handle(goAsync()) { renderControls(intArrayOf(id)) }
    }

    companion object {
        const val ACTION_TAP = "xyz.draumaz.hearth.widget.TAP"
        const val EXTRA_ENTITY = "xyz.draumaz.hearth.widget.ENTITY"
    }
}

/** The home screen camera widget; [HomeWidgets] draws it and fetches its stills. */
class CameraWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            widgets(context).handle(goAsync()) { refreshCamera() }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        widgets(context).handle(goAsync()) { refreshCamera() }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        widgets(context).handle(goAsync()) { renderCamera(intArrayOf(id)) }
    }

    companion object {
        const val ACTION_REFRESH = "xyz.draumaz.hearth.widget.REFRESH"
    }
}

private fun widgets(context: Context) = (context.applicationContext as HearthApp).widgets

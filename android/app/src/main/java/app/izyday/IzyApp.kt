package app.izyday

import android.app.Application
import app.izyday.widget.Widgets

class IzyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Widgets.createChannels(this)
    }
}

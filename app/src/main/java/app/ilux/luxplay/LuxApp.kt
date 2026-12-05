package app.ilux.luxplay

import android.app.Application
import app.ilux.luxplay.data.Store

class LuxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}

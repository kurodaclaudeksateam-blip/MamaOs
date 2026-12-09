package com.mamaos.senior

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context

class MamaDeviceAdmin : DeviceAdminReceiver() {
    companion object {
        fun component(ctx: Context) = ComponentName(ctx, MamaDeviceAdmin::class.java)
    }
}

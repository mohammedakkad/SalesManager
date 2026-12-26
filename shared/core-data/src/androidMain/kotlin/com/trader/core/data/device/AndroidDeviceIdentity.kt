package com.trader.core.data.device

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.trader.core.domain.free.DeviceIdentity
import java.util.UUID

/** Android gives every application its own id of the device, which stays when the application's data is cleared. */
@SuppressLint("HardwareIds")
fun androidDeviceIdentity(context: Context): DeviceIdentity {
    val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
    val brand = Build.MANUFACTURER.orEmpty()
    val model = Build.MODEL.orEmpty()
    return DeviceIdentity(
        key = deviceKey(id.ifBlank { rememberedId(context) }),
        platform = "Android ${Build.VERSION.RELEASE}",
        model = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model".trim(),
        appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty(),
    )
}

private fun rememberedId(context: Context): String {
    val preferences = context.getSharedPreferences("free_use_device", Context.MODE_PRIVATE)
    return preferences.getString("id", null) ?: UUID.randomUUID().toString().also { preferences.edit().putString("id", it).commit() }
}

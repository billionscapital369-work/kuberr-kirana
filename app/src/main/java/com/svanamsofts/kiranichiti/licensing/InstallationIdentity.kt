package com.svanamsofts.kiranichiti.licensing

import android.content.Context
import java.util.UUID

/** Random per-installation ID. Reinstall recovery requires an owner-authorized replacement key. */
class InstallationIdentity(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "kuberr-kirana-licensing",
        Context.MODE_PRIVATE,
    )

    @Synchronized
    fun getOrCreate(): String {
        preferences.getString(KEY_INSTALLATION_ID, null)?.let { return it }
        val generated = UUID.randomUUID().toString()
        check(preferences.edit().putString(KEY_INSTALLATION_ID, generated).commit()) {
            "Could not persist this installation's licence identity"
        }
        return generated
    }

    companion object {
        private const val KEY_INSTALLATION_ID = "installation-id"
    }
}

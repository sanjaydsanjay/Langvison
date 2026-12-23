package com.linguavision.ai.core.datastore

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.userPrefsStore by preferencesDataStore(name = "linguavision_prefs")

@Singleton
class UserPrefsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val keyOnboardingDone = booleanPreferencesKey("onboarding_done")
    private val keyLastTargetLang = stringPreferencesKey("last_target_lang")

    val onboardingDone: Flow<Boolean> = context.userPrefsStore.data.map { prefs ->
        prefs[keyOnboardingDone] ?: false
    }

    val lastTargetLang: Flow<String> = context.userPrefsStore.data.map { prefs ->
        prefs[keyLastTargetLang] ?: "kn"
    }

    suspend fun setOnboardingDone(done: Boolean) {
        context.userPrefsStore.edit { it[keyOnboardingDone] = done }
    }

    suspend fun setLastTargetLang(code: String) {
        context.userPrefsStore.edit { it[keyLastTargetLang] = code }
    }
}

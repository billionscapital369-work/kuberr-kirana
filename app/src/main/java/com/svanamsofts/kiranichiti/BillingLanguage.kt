package com.svanamsofts.kiranichiti

internal enum class BillingLanguage(val preferenceValue: String) {
    KANNADA("kn"), HINDI("hi"), ENGLISH("en");

    companion object {
        fun fromPreference(value: String?): BillingLanguage = entries.firstOrNull { it.preferenceValue == value } ?: KANNADA
    }
}

internal fun billingText(language: BillingLanguage, key: String): String {
    val strings = when (language) {
        BillingLanguage.KANNADA -> mapOf(
            "title" to "ಕುಬೇರ್ ಕಿರಾಣಿ", "shop" to "ಅಂಗಡಿಯ ಹೆಸರು", "item" to "ವಸ್ತು",
            "qty" to "ಪ್ರಮಾಣ", "rate" to "ದರ", "total" to "ಒಟ್ಟು", "items" to "ವಸ್ತುಗಳು",
        )
        BillingLanguage.HINDI -> mapOf(
            "title" to "कुबेर किराना", "shop" to "दुकान का नाम", "item" to "वस्तु",
            "qty" to "मात्रा", "rate" to "दर", "total" to "कुल", "items" to "वस्तुएँ",
        )
        BillingLanguage.ENGLISH -> mapOf(
            "title" to "KUBERR KIRANA", "shop" to "Shop name", "item" to "Item",
            "qty" to "Qty", "rate" to "Rate", "total" to "Total", "items" to "Items",
        )
    }
    return strings[key] ?: key
}

internal fun resolveVoicePreference(saved: String?): String = when (saved) {
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.HINDI_VOSK_ID,
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.KANNADA_INDICCONFORMER_ID -> saved
    else -> com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.KANNADA_INDICCONFORMER_ID
}

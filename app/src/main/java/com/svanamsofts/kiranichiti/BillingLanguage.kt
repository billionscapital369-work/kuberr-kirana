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
            "nav_sell" to "ಮಾರಾಟ", "nav_print" to "ಮುದ್ರಣ", "nav_bills" to "ಬಿಲ್‌ಗಳು", "nav_settings" to "ಸೆಟ್ಟಿಂಗ್‌ಗಳು",
            "save_bill" to "ಬಿಲ್ ಉಳಿಸಿ", "whatsapp_share" to "WhatsApp ಹಂಚಿಕೆ", "checkout" to "ಪಾವತಿ ಮುಗಿಸಿ",
            "add_item" to "ವಸ್ತು ಸೇರಿಸಿ", "new_bill" to "ಹೊಸ ಬಿಲ್", "resume" to "ಮುಂದುವರಿಸಿ", "history" to "ಇತಿಹಾಸ",
            "catalogue" to "ಉತ್ಪನ್ನ ಪಟ್ಟಿ", "product_name" to "ಉತ್ಪನ್ನದ ಹೆಸರು", "search_products" to "ಉತ್ಪನ್ನ ಹುಡುಕಿ",
            "default_rate" to "ಡೀಫಾಲ್ಟ್ ದರ ₹", "unit" to "ಘಟಕ", "save" to "ಉಳಿಸಿ", "back" to "ಹಿಂದೆ",
            "voice_entry" to "ಆಫ್‌ಲೈನ್ ಧ್ವನಿ ನಮೂದು", "use_transcript" to "ಪಠ್ಯ ಬಳಸಿ", "clear_retry" to "ಅಳಿಸಿ ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ",
            "latest_transcript" to "ಇತ್ತೀಚಿನ ಪಠ್ಯ (ತಿದ್ದುಪಡಿ ಮಾಡಿ)", "recording" to "ಸಾಧನದಲ್ಲಿ ಧ್ವನಿ ದಾಖಲಿಸಲಾಗುತ್ತಿದೆ · ಮುಗಿದಾಗ ನಿಲ್ಲಿಸಿ",
            "processing" to "ಸಾಧನದಲ್ಲೇ ಧ್ವನಿಯನ್ನು ಸಂಸ್ಕರಿಸಲಾಗುತ್ತಿದೆ…", "recognized" to "ಗುರುತಿಸಲಾಗಿದೆ",
            "accept" to "✓ ಸ್ವೀಕರಿಸಿ", "reject" to "ತಿರಸ್ಕರಿಸಿ", "print_page" to "PDF ರಸೀದಿ ಮತ್ತು Bluetooth ಮುದ್ರಣ",
            "saved_bills" to "ಉಳಿಸಿದ ಬಿಲ್‌ಗಳು", "no_catalogue" to "ಉತ್ಪನ್ನಗಳನ್ನು ಮಾರಾಟಗಾರರು ಸ್ಪಷ್ಟವಾಗಿ ಸೇರಿಸಬೇಕು; ಧ್ವನಿಯಿಂದ ಸ್ವಯಂಚಾಲಿತವಾಗಿ ಉತ್ಪನ್ನ ಸೃಷ್ಟಿಯಾಗುವುದಿಲ್ಲ.",
        )
        BillingLanguage.HINDI -> mapOf(
            "title" to "कुबेर किराना", "shop" to "दुकान का नाम", "item" to "वस्तु",
            "qty" to "मात्रा", "rate" to "दर", "total" to "कुल", "items" to "वस्तुएँ",
            "nav_sell" to "बिक्री", "nav_print" to "प्रिंट", "nav_bills" to "बिल", "nav_settings" to "सेटिंग्स",
            "save_bill" to "बिल सहेजें", "whatsapp_share" to "WhatsApp साझा करें", "checkout" to "भुगतान पूरा करें",
            "add_item" to "वस्तु जोड़ें", "new_bill" to "नया बिल", "resume" to "जारी रखें", "history" to "इतिहास",
            "catalogue" to "उत्पाद सूची", "product_name" to "उत्पाद का नाम", "search_products" to "उत्पाद खोजें",
            "default_rate" to "डिफ़ॉल्ट दर ₹", "unit" to "इकाई", "save" to "सहेजें", "back" to "वापस",
            "voice_entry" to "ऑफ़लाइन आवाज़ से बिलिंग", "use_transcript" to "ट्रांसक्रिप्ट इस्तेमाल करें", "clear_retry" to "साफ़ करें और फिर कोशिश करें",
            "latest_transcript" to "नवीनतम ट्रांसक्रिप्ट (संपादित करें)", "recording" to "डिवाइस पर रिकॉर्डिंग · पूरा होने पर रोकें",
            "processing" to "डिवाइस पर आवाज़ संसाधित हो रही है…", "recognized" to "पहचाना गया",
            "accept" to "✓ स्वीकार करें", "reject" to "अस्वीकार करें", "print_page" to "PDF रसीद और Bluetooth प्रिंट",
            "saved_bills" to "सहेजे गए बिल", "no_catalogue" to "उत्पाद विक्रेता द्वारा स्पष्ट रूप से जोड़े जाते हैं; आवाज़ से स्वतः उत्पाद नहीं बनते।",
        )
        BillingLanguage.ENGLISH -> mapOf(
            "title" to "KUBERR KIRANA", "shop" to "Shop name", "item" to "Item",
            "qty" to "Qty", "rate" to "Rate", "total" to "Total", "items" to "Items",
            "nav_sell" to "Sell", "nav_print" to "Print", "nav_bills" to "Bills", "nav_settings" to "Settings",
            "save_bill" to "Save Bill", "whatsapp_share" to "WhatsApp Share", "checkout" to "Checkout",
            "add_item" to "Add item", "new_bill" to "New bill", "resume" to "Resume", "history" to "History",
            "catalogue" to "Product catalogue", "product_name" to "Product name", "search_products" to "Search products",
            "default_rate" to "Default rate ₹", "unit" to "Unit", "save" to "Save", "back" to "Back",
            "voice_entry" to "Offline voice entry", "use_transcript" to "Use transcript", "clear_retry" to "Clear & retry",
            "latest_transcript" to "Latest transcript (editable)", "recording" to "Recording on device · tap Stop recording when done",
            "processing" to "Processing this utterance on device…", "recognized" to "Recognized",
            "accept" to "✓ Accept", "reject" to "Reject", "print_page" to "PDF receipts and Bluetooth printing",
            "saved_bills" to "Saved bills", "no_catalogue" to "Products are added explicitly by the seller; speech never creates products automatically.",
        )
    }
    return strings[key] ?: key
}

internal fun resolveVoicePreference(saved: String?): String = when (saved) {
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.HINDI_VOSK_ID,
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.KANNADA_INDICCONFORMER_ID,
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.ENGLISH_VOSK_ID,
    com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.SHRUTI_NEEDLE_ID -> saved
    else -> com.svanamsofts.kiranichiti.voice.OfflineSpeechModels.SHRUTI_NEEDLE_ID
}

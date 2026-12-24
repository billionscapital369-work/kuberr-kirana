package com.svanamsofts.kiranichiti

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.svanamsofts.kiranichiti.billing.*
import com.svanamsofts.kiranichiti.licensing.InstallationIdentity
import com.svanamsofts.kiranichiti.licensing.LicenseClockGuard
import com.svanamsofts.kiranichiti.licensing.LicenseVerification
import com.svanamsofts.kiranichiti.licensing.OfflineLicenseVerifier
import com.svanamsofts.kiranichiti.licensing.OfflineLicensePublicKey
import com.svanamsofts.kiranichiti.database.BillingRepository
import com.svanamsofts.kiranichiti.database.DatabaseProvider
import com.svanamsofts.kiranichiti.database.SavedBill
import com.svanamsofts.kiranichiti.printing.BluetoothEscPosPrinter
import com.svanamsofts.kiranichiti.printing.NetworkEscPosPrinter
import com.svanamsofts.kiranichiti.printing.NetworkPrinterConfig
import com.svanamsofts.kiranichiti.printing.Receipt
import com.svanamsofts.kiranichiti.printing.ReceiptPdf
import com.svanamsofts.kiranichiti.printing.formatRupees
import com.svanamsofts.kiranichiti.printing.toReceipt
import com.svanamsofts.kiranichiti.printing.toUnpaidDraftReceipt
import com.svanamsofts.kiranichiti.voice.OfflineSpeechRecognizer
import com.svanamsofts.kiranichiti.voice.OfflineSpeechModels
import com.svanamsofts.kiranichiti.voice.OfflineSpeechRecognizerFactory
import com.svanamsofts.kiranichiti.voice.RecognitionCaptureGuard
import com.svanamsofts.kiranichiti.voice.BalancePaymentCaptureTargetGuard
import com.svanamsofts.kiranichiti.voice.BoundedVoiceResultQueue
import com.svanamsofts.kiranichiti.voice.QueuedVoiceResult
import com.svanamsofts.kiranichiti.voice.VoiceResultOffer
import com.svanamsofts.kiranichiti.voice.dispatchRetainedVoiceResult
import com.svanamsofts.kiranichiti.voice.VoiceAdditionHistory
import com.svanamsofts.kiranichiti.voice.VoiceBillingCommand
import com.svanamsofts.kiranichiti.voice.VoiceBillingCommandParser
import com.svanamsofts.kiranichiti.voice.VoiceCaptureMessages
import com.svanamsofts.kiranichiti.voice.SpokenNumberNormalizer
import com.svanamsofts.kiranichiti.voice.applyConfirmedVoiceCommand
import com.svanamsofts.kiranichiti.voice.previewVoiceCommand
import com.svanamsofts.kiranichiti.voice.replaceLineFromVoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = BillingRepository(DatabaseProvider.get(applicationContext).billingDao())
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF123F5A),
                    secondary = Color(0xFF087F83),
                    background = Color.White,
                    surface = Color.White,
                    onSurface = Color(0xFF173247),
                ),
            ) { BillingScreen(repository) }
        }
    }
}

@Composable
private fun BillingScreen(repository: BillingRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appPreferences = remember(context) { context.getSharedPreferences("kuberr-billing-preferences", android.content.Context.MODE_PRIVATE) }
    var displayLanguage by remember { mutableStateOf(BillingLanguage.fromPreference(appPreferences.getString("display-language", null))) }
    var bill by remember { mutableStateOf(Bill()) }
    var shopName by remember { mutableStateOf("KUBERR KIRANA") }
    var itemName by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var selectedUnit by remember { mutableStateOf<MeasureUnit?>(null) }
    var selectedRateUnitBasis by remember { mutableStateOf(RateUnitBasis.PER_SELECTED_UNIT) }
    var activeCell by remember { mutableStateOf("item") }
    var pendingProductConfirmation by remember { mutableStateOf(false) }
    var voiceDraftActive by remember { mutableStateOf(false) }
    var draftSpokenText by remember { mutableStateOf<String?>(null) }
    var draftLineTotalPaise by remember { mutableStateOf<Long?>(null) }
    var lineTotalText by remember { mutableStateOf("") }
    var lineTotalConfirmed by remember { mutableStateOf(false) }
    var draftBeforeQueuedResult by remember { mutableStateOf<VoiceDraftSnapshot?>(null) }
    var currentlyProcessingVoiceResultId by remember { mutableStateOf<Long?>(null) }
    var stagedQueuedVoiceResultId by remember { mutableStateOf<Long?>(null) }
    val queuedVoiceResults = remember { BoundedVoiceResultQueue(capacity = 8) }
    var voiceQueueRevision by remember { mutableIntStateOf(0) }
    val itemFocusRequester = remember { FocusRequester() }
    val quantityFocusRequester = remember { FocusRequester() }
    val rateFocusRequester = remember { FocusRequester() }
    val totalFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var priceText by remember { mutableStateOf("") }
    val queuedVoicePending = remember(voiceQueueRevision) { queuedVoiceResults.hasPending() }
    val draftHasContent = itemName.isNotBlank() || quantity.isNotBlank() || selectedUnit != null || priceText.isNotBlank() || lineTotalText.isNotBlank() || draftLineTotalPaise != null || queuedVoicePending
    var discountText by remember { mutableStateOf("") }
    var adjustmentText by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var selectedPage by remember { mutableStateOf(1) }
    val installationId = remember(context) { InstallationIdentity(context).getOrCreate() }
    var activationKey by remember { mutableStateOf(appPreferences.getString("offline-license-key", "").orEmpty()) }
    var licenseStatus by remember { mutableStateOf("Licence not activated on this installation.") }
    var licenseStatusIsError by remember { mutableStateOf(false) }
    val ownerPublicKey = OfflineLicensePublicKey.VALUE
    LaunchedEffect(installationId, ownerPublicKey) {
        val now = System.currentTimeMillis()
        val lastSeen = appPreferences.getLong("license-last-seen", 0L)
        if (!LicenseClockGuard.isClockAcceptable(now, lastSeen)) {
            licenseStatus = "Device date moved backwards. Correct the date before checking the licence."
            licenseStatusIsError = true
        } else {
            appPreferences.edit().putLong("license-last-seen", LicenseClockGuard.nextLastSeen(now, lastSeen)).apply()
            if (activationKey.isNotBlank() && ownerPublicKey.isNotBlank()) {
                when (val result = OfflineLicenseVerifier.verify(activationKey, ownerPublicKey, installationId, now)) {
                    is LicenseVerification.Valid -> {
                        licenseStatus = "Active · ${result.license.term.name.replace('_', ' ')}"
                        licenseStatusIsError = false
                    }
                    is LicenseVerification.Rejected -> {
                        licenseStatus = "Saved key is not valid: ${result.reason.name.lowercase().replace('_', ' ')}"
                        licenseStatusIsError = true
                    }
                }
            } else if (ownerPublicKey.isBlank()) {
                licenseStatus = "Activation setup is pending owner public-key configuration."
                licenseStatusIsError = false
            }
        }
    }
    var checkoutOpen by remember { mutableStateOf(false) }
    var receipt by remember { mutableStateOf<Receipt?>(null) }
    var editLine by remember { mutableStateOf<BillLine?>(null) }
    val openBills by repository.unfinished.collectAsState(initial = emptyList())
    val history by repository.history.collectAsState(initial = emptyList())
    val catalogue by repository.catalogue.collectAsState(initial = emptyList())
    var restoredOnLaunch by remember { mutableStateOf(false) }
    var showResume by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var creditCollectionBill by remember { mutableStateOf<com.svanamsofts.kiranichiti.database.BillEntity?>(null) }
    var creditCollectionAmount by remember { mutableStateOf("") }
    var creditCollectionMode by remember { mutableStateOf(PaymentMode.CASH) }
    var creditCollectionBusy by remember { mutableStateOf(false) }
    var creditCollectionVoiceSummary by remember { mutableStateOf<String?>(null) }
    var pendingBalanceVoicePermissionBillId by remember { mutableStateOf<String?>(null) }
    var balanceVoiceCaptureRequest by remember { mutableIntStateOf(0) }
    var catalogueName by remember { mutableStateOf("") }
    var catalogueRate by remember { mutableStateOf("") }
    var catalogueSearch by remember { mutableStateOf("") }
    var catalogueSuggestionsOpen by remember { mutableStateOf(false) }
    var catalogueUnit by remember { mutableStateOf(MeasureUnit.PIECE) }
    var catalogueUnitExpanded by remember { mutableStateOf(false) }
    var catalogueRateBasis by remember { mutableStateOf(RateUnitBasis.PER_SELECTED_UNIT) }
    var catalogueRateBasisExpanded by remember { mutableStateOf(false) }
    var catalogueNotice by remember { mutableStateOf<String?>(null) }
    var voiceTranscript by remember { mutableStateOf("") }
    var voicePreview by remember { mutableStateOf<com.svanamsofts.kiranichiti.voice.VoiceCommandPreview?>(null) }
    var recognizedItemCommand by remember { mutableStateOf<VoiceBillingCommand.AddItem?>(null) }
    var voiceListening by remember { mutableStateOf(false) }
    var voicePreparing by remember { mutableStateOf(false) }
    var voiceProcessing by remember { mutableStateOf(false) }
    var voiceMessage by remember { mutableStateOf<String?>(null) }
    val initialVoiceModelId = remember(appPreferences) {
        val saved = appPreferences.getString("voice-model", null)
        val migrated = appPreferences.getBoolean("shruti-default-migrated", false)
        val resolved = if (!migrated && (saved == null || saved == OfflineSpeechModels.KANNADA_INDICCONFORMER_ID)) {
            OfflineSpeechModels.SHRUTI_NEEDLE_ID
        } else resolveVoicePreference(saved)
        if (!migrated) appPreferences.edit().putBoolean("shruti-default-migrated", true).apply()
        resolved
    }
    var selectedVoiceModelId by remember { mutableStateOf(initialVoiceModelId) }
    var pendingVoiceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val queueOfferHandler = remember { mutableStateOf<(VoiceResultOffer) -> Unit>({}) }
    val queueActivationHandler = remember { mutableStateOf<(QueuedVoiceResult) -> Unit>({}) }
    val resolveQueuedResultHandler = remember { mutableStateOf<(Boolean) -> Unit>({ _ -> }) }
    val stopVoiceCaptureHandler = remember { mutableStateOf<() -> Unit>({}) }
    val voiceAdditionHistory = remember { VoiceAdditionHistory() }
    var correctingLineId by remember { mutableStateOf<String?>(null) }
    var selectedBillLineId by remember { mutableStateOf<String?>(null) }
    val captureGuard = remember { RecognitionCaptureGuard() }
    val balancePaymentCaptureTarget = remember { BalancePaymentCaptureTargetGuard() }
    val finalHandler = remember { mutableStateOf<(String, Long?) -> Unit>({ _, _ -> }) }
    val catalogueKeywords = remember(catalogue) {
        (catalogue.map { it.name } + listOf(
            "ಅಕ್ಕಿ", "akki", "rice", "ಸಕ್ಕರೆ", "sakkare", "sugar", "ಗೋಧಿ", "wheat",
            "ಎಣ್ಣೆ", "enne", "oil", "ಹಾಲು", "haalu", "milk", "ಉಪ್ಪು", "uppu", "salt",
            "ತೊಗರಿ ಬೇಳೆ", "toor dal", "ಕಡಲೆ ಬೇಳೆ", "chana dal", "ಅವಲಕ್ಕಿ", "avalakki",
            "ರಾಗಿ", "ragi", "ಜೋಳ", "jowar", "ಈರುಳ್ಳಿ", "eerulli", "onion",
            "ಆಲೂಗಡ್ಡೆ", "alugadde", "potato", "ಟೊಮೇಟೊ", "tomato", "ಮೆಣಸಿನ ಪುಡಿ",
            "chilli powder", "ಅರಿಶಿನ", "arishina", "turmeric", "ಜೀರಿಗೆ", "jeera",
            "ಸಾಸಿವೆ", "sasive", "mustard", "ಕೊತ್ತಂಬರಿ", "kothambari", "coriander",
            "ತೆಂಗಿನಕಾಯಿ", "coconut", "ಬಾಳೆಹಣ್ಣು", "banana", "ಸಾಬೂನು", "soap",
            "ಚಹಾ", "tea", "ಕಾಫಿ", "coffee", "bread", "biscuit", "ಮಸಾಲೆ", "masala",
        )).filter(String::isNotBlank).distinct().take(128)
    }
    val voiceSession = remember(context, selectedVoiceModelId, catalogueKeywords) {
        OfflineSpeechRecognizerFactory.create(
            context.applicationContext,
            selectedVoiceModelId,
            enableKannada = selectedVoiceModelId == OfflineSpeechModels.KANNADA_INDICCONFORMER_ID ||
                selectedVoiceModelId == OfflineSpeechModels.SHRUTI_NEEDLE_ID,
            listener = object : OfflineSpeechRecognizer.Listener {
            override fun onPartialTranscript(text: String) { /* Ignore unscoped callbacks. */ }
            override fun onPartialTranscript(text: String, captureId: Long) {
                if (text.isNotBlank()) scope.launch {
                    if (captureGuard.accepts(captureId) && queuedVoiceResults.active() == null) voiceTranscript = text
                }
            }
            override fun onFinalTranscript(text: String) { /* Ignore unscoped callbacks. */ }
            override fun onFinalTranscript(text: String, captureId: Long) {
                if (text.isNotBlank()) {
                    val offer = queuedVoiceResults.offer(captureId, captureGuard.current(), text)
                    scope.launch { dispatchRetainedVoiceResult(offer) { queueOfferHandler.value(offer) } }
                }
            }
            override fun onCaptureFinalTranscript(text: String, captureId: Long, deliver: Boolean) {
                val offer = if (deliver && text.isNotBlank())
                    queuedVoiceResults.offer(captureId, captureGuard.current(), text)
                else null
                scope.launch {
                    if (offer != null) dispatchRetainedVoiceResult(offer) { queueOfferHandler.value(offer) }
                    if (captureGuard.invalidateIfCurrent(captureId)) {
                        voiceListening = false
                        voiceProcessing = false
                    }
                }
            }
            override fun onRecognitionError(message: String) { /* Ignore unscoped callbacks. */ }
            override fun onRecognitionError(message: String, captureId: Long) {
                scope.launch {
                    if (captureGuard.accepts(captureId)) {
                        captureGuard.invalidate()
                        voiceListening = false
                        voiceProcessing = false
                        correctingLineId = null
                        voiceMessage = message
                    }
                }
            }
            },
            keywords = catalogueKeywords,
        )
    }
    val cancelBalancePaymentVoiceCapture: () -> Unit = {
        balancePaymentCaptureTarget.cancel()
        balanceVoiceCaptureRequest += 1
        pendingBalanceVoicePermissionBillId = null
        captureGuard.invalidate()
        runCatching { voiceSession.cancelListening() }
        voiceListening = false
        voicePreparing = false
        voiceProcessing = false
    }
    LaunchedEffect(displayLanguage) {
        appPreferences.edit().putString("display-language", displayLanguage.preferenceValue).apply()
    }
    LaunchedEffect(selectedVoiceModelId) {
        appPreferences.edit().putString("voice-model", selectedVoiceModelId).apply()
    }
    queueActivationHandler.value = { queued ->
        draftBeforeQueuedResult = VoiceDraftSnapshot(
            itemName, quantity, selectedUnit, priceText, draftLineTotalPaise, lineTotalText,
            lineTotalConfirmed, pendingProductConfirmation, voiceDraftActive,
            draftSpokenText, activeCell, stagedQueuedVoiceResultId, correctingLineId,
        )
        currentlyProcessingVoiceResultId = queued.id
        stagedQueuedVoiceResultId = null
        finalHandler.value(queued.transcript, queued.captureId)
    }
    resolveQueuedResultHandler.value = { accepted ->
        val next = if (accepted) queuedVoiceResults.acceptActive() else queuedVoiceResults.rejectActive()
        draftBeforeQueuedResult = null
        currentlyProcessingVoiceResultId = null
        stagedQueuedVoiceResultId = null
        voiceQueueRevision += 1
        if (next != null) queueActivationHandler.value(next) else voiceTranscript = ""
    }
    val rejectQueuedResultHandler = remember { mutableStateOf<() -> Unit>({}) }
    rejectQueuedResultHandler.value = {
        draftBeforeQueuedResult?.let { previous ->
            itemName = previous.itemName
            quantity = previous.quantity
            selectedUnit = previous.unit
            priceText = previous.priceText
            draftLineTotalPaise = previous.lineTotalPaise
            lineTotalText = previous.lineTotalText
            lineTotalConfirmed = previous.lineTotalConfirmed
            pendingProductConfirmation = previous.pendingProductConfirmation
            voiceDraftActive = previous.voiceDraftActive
            draftSpokenText = previous.spokenText
            activeCell = previous.activeCell
            stagedQueuedVoiceResultId = previous.stagedQueuedResultId
            previous.restoreCorrectionTarget { correctingLineId = it }
        }
        voiceTranscript = ""
        voiceMessage = "Voice result rejected. Existing draft values were preserved."
        resolveQueuedResultHandler.value(false)
    }
    stopVoiceCaptureHandler.value = { runCatching { voiceSession.stopListening() } }
    queueOfferHandler.value = { offer ->
        voiceQueueRevision += 1
        when (offer) {
            VoiceResultOffer.ACTIVE -> queuedVoiceResults.active()?.let(queueActivationHandler.value)
            VoiceResultOffer.OVERFLOW_RETAINED -> {
                stopVoiceCaptureHandler.value()
                voiceListening = false
                voiceProcessing = false
                voiceMessage = "Voice queue is full. Recording stopped; this extra result was retained for review. Finish or reject queued results before listening again."
            }
            VoiceResultOffer.OVERFLOW_REJECTED -> {
                voiceMessage = "The voice queue reached its limit. Capture stopped; repeat the unretained endpoint after reviewing queued results."
            }
            VoiceResultOffer.STALE_CAPTURE -> Unit
            VoiceResultOffer.EMPTY -> Unit
            VoiceResultOffer.QUEUED -> Unit
        }
    }
    val activeQueuedVoiceResult = remember(voiceQueueRevision) { queuedVoiceResults.active() }
    val commitDraftItem: () -> Unit = {
        val currentQuantity = quantity.toLongOrNull()
        val currentPrice = runCatching { parseRupeesPaise(priceText) }
        if (activeQueuedVoiceResult != null && stagedQueuedVoiceResultId != activeQueuedVoiceResult.id) {
            notice = "Review, correct or reject the queued transcript before adding this row."
        } else if (pendingProductConfirmation) {
            notice = "Accept or reject the recognized product before adding the row."
        } else if (draftLineTotalPaise != null && !lineTotalConfirmed) {
            notice = "Confirm the explicitly spoken line total before adding the row."
        } else if (itemName.isBlank() || currentQuantity == null || currentQuantity <= 0 || selectedUnit == null) {
            notice = "Enter an item name, positive quantity and unit."
        } else if (lineTotalText.isNotBlank() && draftLineTotalPaise == null) {
            notice = "Enter a valid line total or clear the Total field."
        } else if (currentPrice.isFailure) {
            notice = currentPrice.exceptionOrNull()?.message ?: "Enter a valid rate."
        } else {
            val line = BillLine(
                name = itemName.trim(),
                originalSpokenText = draftSpokenText,
                quantity = currentQuantity,
                unit = requireNotNull(selectedUnit),
                rateUnitBasis = selectedRateUnitBasis,
            ).let { draft -> when {
                draftLineTotalPaise != null -> draft.confirmLineTotal(requireNotNull(draftLineTotalPaise))
                currentPrice.getOrNull() != null -> draft.confirmPrice(requireNotNull(currentPrice.getOrNull()))
                else -> draft
            } }
            runCatching { bill.add(line) }.onSuccess { updated ->
                bill = updated
                if (voiceDraftActive) voiceAdditionHistory.record(line.lineId)
                pendingProductConfirmation = false
                recognizedItemCommand = null
                voiceDraftActive = false
                draftSpokenText = null
                draftLineTotalPaise = null
                lineTotalText = ""
                lineTotalConfirmed = false
                itemName = ""
                quantity = ""
                selectedUnit = null
                selectedRateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT
                priceText = ""
                activeCell = "item"
                if (queuedVoiceResults.active() != null) resolveQueuedResultHandler.value(true)
                notice = if (line.priceStatus == PriceStatus.PRICE_REQUIRED) "Item added. Seller-confirmed rate is required before checkout." else "Item added."
                focusManager.clearFocus()
                scope.launch {
                    runCatching { repository.save(updated, shopName = shopName, details = "Added ${line.name}", lineId = line.lineId) }
                        .onFailure { notice = "Item is on screen but could not be saved: ${it.message}" }
                    kotlinx.coroutines.delay(80)
                    itemFocusRequester.requestFocus()
                }
            }.onFailure { notice = it.message ?: "The item was not added." }
        }
    }
    finalHandler.value = final@{ text, captureId ->
        voiceTranscript = text
        // A seller may speak the item/quantity first, then its rate as a second
        // short phrase. Route that second phrase directly into the Rate cell
        // instead of asking the full item parser to find another quantity/unit.
        val ratePhrase = text.trim()
            .replace(Regex("(?i)^(?:rate|price|दर|ಬೆಲೆ|ದರ)\\s*[:,-]?\\s*"), "")
            .trim()
        val explicitRateCue = Regex("(?i)^(?:rate|price|दर|ಬೆಲೆ|ದರ)\\b").containsMatchIn(text.trim())
        val rateEntryReady = correctingLineId == null &&
            itemName.isNotBlank() && quantity.toLongOrNull()?.let { it > 0L } == true &&
            selectedUnit != null && priceText.isBlank() &&
            (draftLineTotalPaise == null || explicitRateCue) &&
            (activeCell == "rate" || explicitRateCue)
        if (rateEntryReady) {
            val amountPaise = runCatching { parseRupeesPaise(ratePhrase) }.getOrNull()
                ?: SpokenNumberNormalizer.parse(ratePhrase)?.let { amount ->
                    runCatching { Math.multiplyExact(amount, 100L) }.getOrNull()
                }
            if (amountPaise != null && amountPaise > 0L) {
                priceText = amountPaise.toRupeesText()
                draftLineTotalPaise = null
                lineTotalText = ""
                lineTotalConfirmed = false
                activeCell = "rate"
                stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                voiceMessage = "Rate recognized as ₹${priceText}. Review it, then add the item."
                scope.launch { rateFocusRequester.requestFocus() }
                return@final
            }
        }
        val explicitTotalCue = Regex("(?i)^(?:total|amount|ಟೋಟಲ್|ಒಟ್ಟು|कुल|टोटल)\\b").containsMatchIn(text.trim())
        val totalPhrase = text.trim().replace(
            Regex("(?i)^(?:total|amount|टोटल|कुल|ಒಟ್ಟು|ಟೋಟಲ್)\\s*[:,-]?\\s*"), "",
        ).trim()
        val totalEntryReady = correctingLineId == null &&
            itemName.isNotBlank() && quantity.toLongOrNull()?.let { it > 0L } == true &&
            selectedUnit != null && (explicitTotalCue || (activeCell == "total" && !explicitRateCue))
        if (totalEntryReady) {
            val amountPaise = runCatching { parseRupeesPaise(totalPhrase) }.getOrNull()
                ?: SpokenNumberNormalizer.parse(totalPhrase)?.let { amount ->
                    runCatching { Math.multiplyExact(amount, 100L) }.getOrNull()
                }
            if (amountPaise != null && amountPaise > 0L) {
                priceText = ""
                draftLineTotalPaise = amountPaise
                lineTotalText = amountPaise.toRupeesText()
                lineTotalConfirmed = false
                activeCell = "total"
                stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                voiceMessage = "Line total recognized as ₹${lineTotalText}. Confirm it, then Apply."
                scope.launch { totalFocusRequester.requestFocus() }
                return@final
            }
        }
        when (val command = VoiceBillingCommandParser.parse(text)) {
                is VoiceBillingCommand.RecordBalancePayment -> {
                    val selected = creditCollectionBill
                    if (selected == null || !balancePaymentCaptureTarget.accepts(selected.id, captureId)) {
                        balancePaymentCaptureTarget.cancel()
                        voiceMessage = "This voice result no longer belongs to the open bill. Reopen the bill and record the amount again. No payment was recorded."
                    } else if (command.amountPaise > selected.balanceDuePaise) {
                        balancePaymentCaptureTarget.finish(selected.id, captureId)
                        creditCollectionVoiceSummary = "Amount exceeds the outstanding balance. Nothing was recorded."
                        voiceMessage = "The spoken amount exceeds this bill's outstanding balance. Correct the amount; nothing was recorded."
                    } else {
                        creditCollectionAmount = java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()
                        creditCollectionMode = command.mode
                        val remaining = selected.balanceDuePaise - command.amountPaise
                        creditCollectionVoiceSummary = "Voice proposal · ${command.mode.name}: ₹${java.math.BigDecimal.valueOf(command.amountPaise, 2).toPlainString()} · Remaining after confirmation: ₹${java.math.BigDecimal.valueOf(remaining, 2).toPlainString()}."
                        voiceMessage = "Review the voice-entered balance collection, then press Confirm received. No money was recorded yet."
                        balancePaymentCaptureTarget.finish(selected.id, captureId)
                    }
                    captureGuard.invalidate()
                    voiceSession.cancelListening()
                    voiceListening = false
                    voiceProcessing = false
                    return@final
                }
                is VoiceBillingCommand.SetBillDiscount, is VoiceBillingCommand.SetBillAdjustment -> {
                    voicePreview = previewVoiceCommand(bill, command, selectedBillLineId)
                    captureGuard.invalidate()
                    voiceSession.cancelListening()
                    voiceListening = false
                    voiceProcessing = false
                    voiceMessage = "Review the proposed bill-level total change before confirming."
                    return@final
                }
                is VoiceBillingCommand.AddItems -> {
                    voicePreview = previewVoiceCommand(bill, command, selectedBillLineId)
                    captureGuard.invalidate()
                    voiceSession.cancelListening()
                    voiceListening = false
                    voiceProcessing = false
                    voiceMessage = "Multiple items recognized. Review the complete group before adding."
                    return@final
                }
                is VoiceBillingCommand.AddItem -> {
                    val replacementId = correctingLineId
                    if (replacementId == null) {
                        stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                        pendingProductConfirmation = true
                        voiceDraftActive = true
                        recognizedItemCommand = command
                        draftSpokenText = command.transcript
                        draftLineTotalPaise = command.lineTotalPaise
                        lineTotalText = command.lineTotalPaise?.toRupeesText().orEmpty()
                        lineTotalConfirmed = false
                        itemName = command.name
                        quantity = command.quantity.toString()
                        selectedUnit = command.unit
                        priceText = command.unitPricePaise?.toRupeesText() ?: ""
                        activeCell = "item"
                        voiceMessage = "Recognized ${command.name}. Accept or reject it in the item row."
                        scope.launch {
                            kotlinx.coroutines.delay(80)
                            itemFocusRequester.requestFocus()
                        }
                    } else runCatching { replaceLineFromVoice(bill, replacementId, command) }
                        .onSuccess { updated ->
                            val line = updated.lines.singleOrNull { it.lineId == replacementId }
                            if (line == null) voiceMessage = "The original row was kept; the correction target is no longer on the bill."
                            else {
                                bill = updated
                                correctingLineId = null
                                pendingVoiceIds = pendingVoiceIds - line.lineId
                                voiceAdditionHistory.record(line.lineId)
                                voiceMessage = "Corrected ${line.name}. Confirm its new price before checkout."
                                scope.launch { runCatching { repository.save(updated, shopName = shopName, eventType = "VOICE_ITEM_CORRECTED", details = "Voice corrected ${line.name}", lineId = line.lineId) }.onFailure { notice = it.message } }
                                if (queuedVoiceResults.active() != null) resolveQueuedResultHandler.value(true)
                            }
                        }.onFailure {
                            correctingLineId = null
                            voiceMessage = it.message ?: "Could not correct the item. The original row was kept."
                        }
                    if (replacementId != null) {
                        captureGuard.invalidate()
                        voiceSession.cancelListening()
                        voiceListening = false
                    }
                }
                is VoiceBillingCommand.Clarify -> {
                    if (correctingLineId == null && activeCell == "item" && isLikelyProductOnly(text)) {
                        stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                        itemName = text.trim()
                        pendingProductConfirmation = true
                        voiceDraftActive = true
                        draftSpokenText = text
                        voiceMessage = "Recognized ${text.trim()}. Accept it in the item row, then enter quantity and unit."
                        scope.launch { kotlinx.coroutines.delay(80); itemFocusRequester.requestFocus() }
                        return@final
                    }
                    if (correctingLineId == null && activeCell == "qty" && itemName.isNotBlank()) {
                        when (val parsed = VoiceBillingCommandParser.parse("$itemName $text")) {
                            is VoiceBillingCommand.AddItem -> {
                                stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                                quantity = parsed.quantity.toString()
                                selectedUnit = parsed.unit
                                activeCell = "rate"
                                voiceMessage = "Quantity ${parsed.quantity} ${parsed.unit.label} recognized. Enter or speak the rate."
                                scope.launch { rateFocusRequester.requestFocus() }
                                return@final
                            }
                            else -> {
                                val spokenQuantity = SpokenNumberNormalizer.parse(text)
                                if (spokenQuantity != null) {
                                    stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                                    quantity = spokenQuantity.toString()
                                    voiceMessage = "Quantity $spokenQuantity recognized. Confirm the unit before moving to Rate."
                                    return@final
                                }
                                val spokenUnit = VoiceBillingCommandParser.parseUnitOnly(text)
                                if (spokenUnit != null) {
                                    stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                                    selectedUnit = spokenUnit
                                    voiceMessage = "Unit ${spokenUnit.label} recognized. Your item name and quantity are unchanged; confirm the row before adding."
                                    return@final
                                }
                            }
                        }
                    }
                    if (correctingLineId == null && activeCell == "rate") {
                        val amountText = text.replace("₹", " ").replace(
                            Regex("(?i)(rate|price|rupees?|रुपये|रुपया|रुपए|ರೂಪಾಯಿ)"), " ",
                        ).trim()
                        val paise = runCatching { parseRupeesPaise(amountText) }.getOrNull()
                            ?: SpokenNumberNormalizer.parse(amountText)?.let { amount -> runCatching { Math.multiplyExact(amount, 100L) }.getOrNull() }
                        if (paise != null) {
                            stagedQueuedVoiceResultId = currentlyProcessingVoiceResultId
                            priceText = paise.toRupeesText()
                            voiceMessage = "Rate recognized as ₹${priceText}. Confirm it before adding the row."
                            return@final
                        }
                    }
                    if (correctingLineId != null) {
                        correctingLineId = null
                        captureGuard.invalidate()
                        voiceSession.cancelListening()
                        voiceListening = false
                    }
                    voiceMessage = "Please correct or repeat: ${command.message}"
                }
                else -> {
                    if (correctingLineId != null) {
                        captureGuard.invalidate()
                        voiceSession.cancelListening()
                        voiceListening = false
                    }
                    correctingLineId = null
                    voiceMessage = "This spoken correction needs review. The original row was kept. Use the item controls or edit it manually."
                }
        }
    }
    val lifecycle = (context as? ComponentActivity)?.lifecycle
    DisposableEffect(lifecycle, voiceSession) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && (voiceListening || voicePreparing || voiceProcessing || correctingLineId != null)) {
                captureGuard.invalidate()
                balancePaymentCaptureTarget.cancel()
                balanceVoiceCaptureRequest += 1
                pendingBalanceVoicePermissionBillId = null
                correctingLineId = null
                voiceSession.cancelListening()
                voiceListening = false
                voicePreparing = false
                voiceProcessing = false
                voiceMessage = "Recording stopped when KUBERR KIRANA went to the background. Retry if needed."
            }
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            voiceSession.close()
        }
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startOfflineVoiceRecording(voiceSession, scope, { voicePreparing = it }, { voiceListening = it }, { voiceProcessing = it }, { voiceMessage = it },
            { lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false }, { captureGuard.setActiveCapture(it) }, { correctingLineId = null })
        else { correctingLineId = null; captureGuard.invalidate(); voiceMessage = microphonePermissionDeniedMessage() }
    }
    val startBalancePaymentVoiceCapture: (com.svanamsofts.kiranichiti.database.BillEntity) -> Unit = { selected ->
        balanceVoiceCaptureRequest += 1
        val requestId = balanceVoiceCaptureRequest
        voiceMessage = null
        voiceTranscript = ""
        creditCollectionVoiceSummary = null
        balancePaymentCaptureTarget.cancel()
        startOfflineVoiceRecording(voiceSession, scope, { voicePreparing = it }, { voiceListening = it }, { voiceProcessing = it }, { voiceMessage = it },
            { lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false &&
                creditCollectionBill?.id == selected.id && balanceVoiceCaptureRequest == requestId },
            { captureId ->
                captureGuard.setActiveCapture(captureId)
                if (captureId != null) balancePaymentCaptureTarget.begin(selected.id, captureId) else balancePaymentCaptureTarget.cancel()
            },
            { correctingLineId = null; balancePaymentCaptureTarget.cancel() })
    }
    val balanceMicrophonePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val expectedBillId = pendingBalanceVoicePermissionBillId
        pendingBalanceVoicePermissionBillId = null
        val selected = creditCollectionBill
        if (granted && selected != null && selected.id == expectedBillId) {
            startBalancePaymentVoiceCapture(selected)
        } else if (!granted && expectedBillId != null) {
            voiceMessage = microphonePermissionDeniedMessage()
        }
    }

    LaunchedEffect(openBills) {
        if (!restoredOnLaunch && openBills.isNotEmpty()) {
            repository.load(openBills.first().id)?.let { saved ->
                bill = saved.bill
                shopName = saved.header.shopName
                discountText = saved.bill.discountPaise.toRupeesText()
                adjustmentText = saved.bill.adjustmentPaise.toSignedRupeesText()
            }
            restoredOnLaunch = true
        }
    }

    Scaffold(bottomBar = {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (selectedPage == 1) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        var unitExpanded by remember { mutableStateOf(false) }
                        val amountPreview = runCatching {
                            draftLineTotalPaise?.let { return@runCatching it.formatRupees() }
                            val q = quantity.toLongOrNull() ?: return@runCatching null
                            if (selectedUnit == null) return@runCatching null
                            val price = parseRupeesPaise(priceText) ?: return@runCatching null
                            if ((selectedUnit == MeasureUnit.GRAM && selectedRateUnitBasis == RateUnitBasis.PER_KILOGRAM) || (selectedUnit == MeasureUnit.MILLILITRE && selectedRateUnitBasis == RateUnitBasis.PER_LITRE)) java.math.BigDecimal.valueOf(q).multiply(java.math.BigDecimal.valueOf(price)).divide(java.math.BigDecimal.valueOf(1000), 0, java.math.RoundingMode.HALF_UP).longValueExact().formatRupees() else Math.multiplyExact(q, price).formatRupees()
                        }.getOrNull()
                        val catalogueMatches = if (itemName.isBlank()) emptyList() else catalogue
                            .filter { it.name.contains(itemName.trim(), ignoreCase = true) }
                            .take(6)
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).height(56.dp)) {
                                OutlinedTextField(
                                    value = itemName,
                                    onValueChange = { corrected ->
                                        itemName = corrected
                                        recognizedItemCommand = recognizedItemCommand?.let { parsed ->
                                            runCatching { com.svanamsofts.kiranichiti.voice.correctRecognizedItemName(parsed, corrected) }.getOrNull()
                                        }
                                        catalogueSuggestionsOpen = corrected.isNotBlank()
                                    },
                                    placeholder = { Text("Item ${bill.lines.size + 1}", maxLines = 1) },
                                    modifier = Modifier.fillMaxWidth().height(56.dp).border(if (activeCell == "item") 1.5.dp else 0.dp, MaterialTheme.colorScheme.secondary).focusRequester(itemFocusRequester).onFocusChanged { if (it.isFocused) activeCell = "item" },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { quantityFocusRequester.requestFocus() }),
                                )
                                DropdownMenu(
                                    expanded = catalogueSuggestionsOpen && activeCell == "item" && itemName.isNotBlank() && catalogueMatches.isNotEmpty(),
                                    onDismissRequest = { catalogueSuggestionsOpen = false },
                                ) {
                                    catalogueMatches.forEach { product ->
                                        DropdownMenuItem(
                                            text = { Text("${product.name} · ${MeasureUnit.valueOf(product.unit).label} · ${product.defaultRatePaise.formatRupees()}${when (product.defaultRateBasis) { RateUnitBasis.PER_KILOGRAM.name -> "/kg"; RateUnitBasis.PER_LITRE.name -> "/L"; else -> "" }}") },
                                            onClick = {
                                                itemName = product.name
                                                catalogueSuggestionsOpen = false
                                                if (selectedUnit == null) selectedUnit = MeasureUnit.valueOf(product.unit)
                                                if (priceText.isBlank() && draftLineTotalPaise == null) { priceText = product.defaultRatePaise.toRupeesText(); selectedRateUnitBasis = runCatching { RateUnitBasis.valueOf(product.defaultRateBasis) }.getOrDefault(RateUnitBasis.PER_SELECTED_UNIT) }
                                                pendingProductConfirmation = false
                                                voiceDraftActive = false
                                                draftSpokenText = null
                                                activeCell = "qty"
                                                quantityFocusRequester.requestFocus()
                                            },
                                        )
                                    }
                                }
                            }
                            Column(Modifier.width(72.dp).height(56.dp).padding(start = 3.dp), horizontalAlignment = Alignment.End) {
                                OutlinedTextField(
                                    value = quantity,
                                    onValueChange = { quantity = it.filter(Char::isDigit) },
                                    placeholder = { Text("Qty", maxLines = 1) },
                                    modifier = Modifier.width(68.dp).height(56.dp).border(if (activeCell == "qty") 1.5.dp else 0.dp, MaterialTheme.colorScheme.secondary).focusRequester(quantityFocusRequester).onFocusChanged { if (it.isFocused) activeCell = "qty" },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { rateFocusRequester.requestFocus() }),
                                )
                                Box {
                                    TextButton(onClick = { unitExpanded = true }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) { Text(selectedUnit?.label ?: "Unit", maxLines = 1, softWrap = false) }
                                    DropdownMenu(expanded = unitExpanded, onDismissRequest = { unitExpanded = false }) {
                                        MeasureUnit.entries.forEach { unit -> DropdownMenuItem(text = { Text(unit.label) }, onClick = { selectedUnit = unit; if ((unit == MeasureUnit.GRAM && selectedRateUnitBasis == RateUnitBasis.PER_LITRE) || (unit == MeasureUnit.MILLILITRE && selectedRateUnitBasis == RateUnitBasis.PER_KILOGRAM) || (unit != MeasureUnit.GRAM && unit != MeasureUnit.MILLILITRE)) selectedRateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT; unitExpanded = false; rateFocusRequester.requestFocus() }) }
                                    }
                                }
                            }
                            Column(Modifier.width(72.dp).padding(start = 3.dp), horizontalAlignment = Alignment.End) {
                                OutlinedTextField(
                                    value = priceText,
                                    onValueChange = {
                                        priceText = it
                                        if (it.isNotBlank()) {
                                            draftLineTotalPaise = null
                                            lineTotalText = ""
                                            lineTotalConfirmed = false
                                        }
                                    },
                                    placeholder = { Text(when (selectedRateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> "₹/kg"; RateUnitBasis.PER_LITRE -> "₹/L"; else -> "₹/${selectedUnit?.label ?: "unit"}" }, maxLines = 1, softWrap = false) },
                                    modifier = Modifier.width(68.dp).height(56.dp).padding(start = 3.dp).border(if (activeCell == "rate") 1.5.dp else 0.dp, MaterialTheme.colorScheme.secondary).focusRequester(rateFocusRequester).onFocusChanged { if (it.isFocused) activeCell = "rate" },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { totalFocusRequester.requestFocus() }),
                                )
    
                                if (selectedUnit == MeasureUnit.GRAM || selectedUnit == MeasureUnit.MILLILITRE) {
                                    var rateBasisMenu by remember { mutableStateOf(false) }
                                    Box {
                                        TextButton(onClick = { rateBasisMenu = true }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                                            Text(when (selectedRateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> "per kg"; RateUnitBasis.PER_LITRE -> "per L"; else -> if (selectedUnit == MeasureUnit.GRAM) "per g" else "per ml" }, maxLines = 1, softWrap = false)
                                        }
                                        DropdownMenu(expanded = rateBasisMenu, onDismissRequest = { rateBasisMenu = false }) {
                                            DropdownMenuItem(text = { Text("Rate per gram") }, onClick = { selectedRateUnitBasis = RateUnitBasis.PER_SELECTED_UNIT; rateBasisMenu = false })
                                            DropdownMenuItem(text = { Text(if (selectedUnit == MeasureUnit.GRAM) "Rate per kilogram" else "Rate per litre") }, onClick = { selectedRateUnitBasis = if (selectedUnit == MeasureUnit.GRAM) RateUnitBasis.PER_KILOGRAM else RateUnitBasis.PER_LITRE; rateBasisMenu = false })
                                        }
                                    }
                                }
                            
                            }
OutlinedTextField(
                                value = lineTotalText.ifBlank { amountPreview.orEmpty() },
                                onValueChange = { entered ->
                                    lineTotalText = entered
                                    if (entered.isBlank()) {
                                        draftLineTotalPaise = null
                                        lineTotalConfirmed = false
                                    } else {
                                        priceText = ""
                                        draftLineTotalPaise = runCatching { parseRupeesPaise(entered) }.getOrNull()
                                        lineTotalConfirmed = draftLineTotalPaise != null && draftLineTotalPaise!! > 0L
                                    }
                                },
                                placeholder = { Text("Total", maxLines = 1, softWrap = false) },
                                modifier = Modifier.width(68.dp).height(56.dp).padding(start = 3.dp).border(if (activeCell == "total") 1.5.dp else 0.dp, MaterialTheme.colorScheme.secondary).focusRequester(totalFocusRequester).onFocusChanged { if (it.isFocused) activeCell = "total" },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { commitDraftItem() }),
                            )

                        }
                        LaunchedEffect(bill.id, bill.lines.size, selectedPage) {
                            if (selectedPage == 1) itemFocusRequester.requestFocus()
                        }
                        if (pendingProductConfirmation) {
                            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Recognized $itemName", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = {
                                    pendingProductConfirmation = false
                                    activeCell = when {
                                        draftLineTotalPaise != null -> "total"
                                        priceText.isNotBlank() -> "rate"
                                        quantity.isNotBlank() && selectedUnit != null -> "rate"
                                        else -> "qty"
                                    }
                                    if (queuedVoiceResults.active() != null) resolveQueuedResultHandler.value(true)
                                    when (activeCell) {
                                        "total" -> totalFocusRequester.requestFocus()
                                        "rate" -> rateFocusRequester.requestFocus()
                                        else -> quantityFocusRequester.requestFocus()
                                    }
                                }) { Text("✓ Accept") }
                                TextButton(onClick = {
                                    if (queuedVoiceResults.active() != null) rejectQueuedResultHandler.value()
                                    else {
                                        pendingProductConfirmation = false
                                        voiceDraftActive = false
                                        draftSpokenText = null
                                        draftLineTotalPaise = null
                                        lineTotalText = ""
                                        lineTotalConfirmed = false
                                        itemName = ""
                                        quantity = ""
                                        selectedUnit = null
                                        priceText = ""
                                        activeCell = "item"
                                        itemFocusRequester.requestFocus()
                                    }
                                }) { Text("Reject") }
                            }
                        }
                        draftLineTotalPaise?.let { spokenTotal ->
                            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Line total ${spokenTotal.formatRupees()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { lineTotalConfirmed = true; lineTotalText = spokenTotal.toRupeesText() }) {
                                    Text(if (lineTotalConfirmed) "✓ Total confirmed" else "Confirm total")
                                }
                            }
                        }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Voice engine: ${OfflineSpeechModels.find(selectedVoiceModelId)?.displayName ?: selectedVoiceModelId}",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                        )
                        TextButton(onClick = { selectedPage = 4 }) {
                            Text("Change", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = !voicePreparing && !voiceProcessing && (!queuedVoicePending || voiceListening),
                            onClick = {
                                if (voiceListening) {
                                    val stopped = runCatching { voiceSession.stopListening() }
                                    voiceListening = false
                                    voiceProcessing = stopped.isSuccess
                                    if (stopped.isFailure) {
                                        voiceSession.cancelListening()
                                        voiceProcessing = false
                                        voiceMessage = VoiceCaptureMessages.RECORDING_FAILED
                                    } else voiceMessage = "Finalizing transcript…"
                                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                    voiceTranscript = ""
                                    voiceMessage = null
                                    startOfflineVoiceRecording(voiceSession, scope, { voicePreparing = it }, { voiceListening = it }, { voiceProcessing = it }, { voiceMessage = it },
                                        { lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false }, { captureGuard.setActiveCapture(it) }, { correctingLineId = null })
                                } else microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                        ) {
                            Text(
                                when {
                                    voiceListening -> "Stop Listening"
                                    voicePreparing -> "Preparing…"
                                    voiceProcessing -> "Processing…"
                                    else -> "Start Listening"
                                },
                                maxLines = 1, softWrap = false, fontSize = 11.sp,
                            )
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            enabled = !voicePreparing && !voiceProcessing,
                            onClick = {
                                if (voiceListening || voicePreparing || voiceProcessing) {
                                    captureGuard.invalidate()
                                    voiceSession.cancelListening()
                                    voiceListening = false
                                    voicePreparing = false
                                    voiceProcessing = false
                                }
                                if (queuedVoiceResults.active() != null) {
                                    rejectQueuedResultHandler.value()
                                } else {
                                    voiceTranscript = ""
                                    voiceMessage = null
                                    pendingProductConfirmation = false
                                    voiceDraftActive = false
                                    draftSpokenText = null
                                    draftLineTotalPaise = null
                                    lineTotalText = ""
                                    lineTotalConfirmed = false
                                    itemName = ""
                                    quantity = ""
                                    selectedUnit = null
                                    priceText = ""
                                    activeCell = "item"
                                    itemFocusRequester.requestFocus()
                                }
                            },
                        ) { Text("Clear & Retry", maxLines = 1, softWrap = false, fontSize = 11.sp) }
                        Button(
                            modifier = Modifier.weight(1f),
                            enabled = itemName.isNotBlank() && !voiceListening && !voicePreparing && !voiceProcessing,
                            onClick = commitDraftItem,
                        ) { Text("Apply", maxLines = 1, softWrap = false, fontSize = 11.sp) }
                    }
                    if (voiceTranscript.isNotBlank()) {
                        Text("Heard: $voiceTranscript", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    voiceMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 2) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("nav_sell", "nav_print", "nav_bills", "nav_settings").forEachIndexed { index, key ->
                    TextButton(onClick = { selectedPage = index + 1 }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                        Text(billingText(displayLanguage, key), maxLines = 1, softWrap = false, fontWeight = if (selectedPage == index + 1) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            HorizontalDivider()
            Text(
                "Developer: www.svanamsofts.com | Vijayapur | 6360953674",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 9.sp,
                maxLines = 1,
                softWrap = false,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(16.dp)) {
            if (receipt != null) {
                ReceiptPanel(
                    receipt = requireNotNull(receipt),
                    onBack = {
                        receipt = null
                        bill = Bill()
                        shopName = "KUBERR KIRANA"
                        discountText = ""
                        adjustmentText = ""
                        notice = null
                    },
                    onShare = { phone ->
                        scope.launch {
                            runCatching { shareReceipt(context, requireNotNull(receipt), phone) }
                                .onFailure { notice = it.message ?: "Could not create or share the PDF." }
                        }
                    },
                    onOpenWhatsApp = { phone ->
                        val digits = phone.filter(Char::isDigit)
                        if (digits.length !in 8..15) notice = "Enter the customer number with country code."
                        else runCatching {
                            val chat = Uri.parse("https://wa.me/$digits").buildUpon()
                                .appendQueryParameter("text", "Bill ${requireNotNull(receipt).billNumber} is ready.")
                                .build()
                            context.startActivity(Intent(Intent.ACTION_VIEW, chat).setPackage("com.whatsapp"))
                        }.onFailure { notice = "WhatsApp personal is unavailable. Use Share PDF to choose another app." }
                    },
                    onPrint = { r, device, width ->
                        scope.launch {
                            val result = runCatching { printReceipt(r, device, width) }
                            notice = result.fold({ "Print sent." }, { it.message ?: "Printer failed. Reconnect and retry." })
                        }
                    },
                    onNetworkPrint = { r, host, port, width ->
                        scope.launch {
                            val result = runCatching { printNetworkReceipt(context, r, host, port, width) }
                            notice = result.fold({ "LAN/Wi-Fi print sent." }, { it.message ?: "Network printer failed. Check the printer IP, same LAN, and port." })
                        }
                    },
                )
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            } else if (checkoutOpen) {
                CheckoutPanel(
                    bill = bill,
                    onCancel = { checkoutOpen = false },
                    onComplete = { payments, creditAllowed ->
                        scope.launch {
                            val result = runCatching {
                                val summary = prepareCheckout(bill, payments, creditAllowed)
                                repository.save(
                                    bill = bill,
                                    status = "COMPLETED",
                                    payments = summary.paymentsToSave,
                                    shopName = shopName,
                                    balanceDuePaise = summary.balanceDuePaise,
                                    eventType = "CHECKOUT_COMPLETED",
                                    details = "Payment received ${summary.receivedPaise}; due ${summary.balanceDuePaise}",
                                )
                                summary
                            }
                            result.onSuccess { summary ->
                                receipt = bill.toReceipt("KC-${bill.id.take(8).uppercase()}", summary.paymentsToSave, shopName = shopName)
                                checkoutOpen = false
                            }.onFailure { notice = it.message ?: "Could not complete checkout." }
                        }
                    },
                )
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(30.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("K", color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                    Text("KUBERR KIRANA", modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = shopName,
                    onValueChange = { shopName = it },
                    label = { Text(billingText(displayLanguage, "shop")) },
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center),
                    singleLine = true,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    listOf(BillingLanguage.KANNADA, BillingLanguage.HINDI, BillingLanguage.ENGLISH).forEach { language ->
                        TextButton(onClick = { displayLanguage = language }) {
                            Text(
                                text = when (language) { BillingLanguage.KANNADA -> "ಕನ್ನಡ"; BillingLanguage.HINDI -> "हिन्दी"; BillingLanguage.ENGLISH -> "English" },
                                fontWeight = if (displayLanguage == language) FontWeight.Bold else FontWeight.Normal,
                                color = if (displayLanguage == language) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (selectedPage == 1) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(billingText(displayLanguage, "item"), Modifier.weight(1f), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                Text(billingText(displayLanguage, "qty"), Modifier.width(72.dp), maxLines = 1, softWrap = false, textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                Text(billingText(displayLanguage, "rate"), Modifier.width(68.dp), maxLines = 1, softWrap = false, textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                Text(billingText(displayLanguage, "total"), Modifier.width(72.dp), maxLines = 1, softWrap = false, textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    items(bill.lines, key = { line -> line.lineId }) { line ->
                        Surface(
                            Modifier.fillMaxWidth().clickable { selectedBillLineId = line.lineId },
                            color = when {
                                line.lineId == selectedBillLineId -> Color(0xFFE2F2F4)
                                line.lineId in pendingVoiceIds -> Color(0xFFEAF7F1)
                                else -> Color(0xFFF7FAFC)
                            },
                        ) {
                            Column {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(line.name + if (line.lineId in pendingVoiceIds) " · CHECK" else "", Modifier.weight(1f).padding(end = 4.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text("${line.quantity} ${line.unit.label}", Modifier.width(72.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                Text(line.unitPricePaise?.let { rate -> rate.formatRupees() + when (line.rateUnitBasis) { RateUnitBasis.PER_KILOGRAM -> "/kg"; RateUnitBasis.PER_LITRE -> "/L"; else -> "" } } ?: "—", Modifier.width(68.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                Text(line.amountPaise?.formatRupees() ?: "—", Modifier.width(72.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (line.lineId in pendingVoiceIds) {
                                    TextButton(onClick = { pendingVoiceIds = pendingVoiceIds - line.lineId; voiceAdditionHistory.confirm(line.lineId); voiceMessage = "${line.name} confirmed." }) { Text("Confirm", maxLines = 1, softWrap = false) }
                                }
                                TextButton(onClick = {
                                    captureGuard.invalidate()
                                    if (voiceListening) voiceSession.cancelListening()
                                    voiceListening = false
                                    voiceProcessing = false
                                    voiceTranscript = ""
                                    voicePreview = null
                                    correctingLineId = line.lineId
                                    voiceMessage = "Correction pending for ${line.name}. Speak the replacement; the current row stays until it parses."
                                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                                        startOfflineVoiceRecording(voiceSession, scope, { voicePreparing = it }, { voiceListening = it }, { voiceProcessing = it }, { voiceMessage = it },
                                            { lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false }, { captureGuard.setActiveCapture(it) }, { correctingLineId = null })
                                    else microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }) { Text("✕", maxLines = 1, softWrap = false, color = MaterialTheme.colorScheme.error) }
                                TextButton(onClick = { editLine = line }) { Text("Edit", maxLines = 1, softWrap = false) }
                                TextButton(onClick = {
                                    runCatching { bill.remove(line.lineId) }.onSuccess { updated ->
                                        voiceAdditionHistory.remove(line.lineId)
                                        pendingVoiceIds = pendingVoiceIds - line.lineId
                                        bill = updated
                                        scope.launch { runCatching { repository.save(updated, shopName = shopName, eventType = "ITEM_REMOVED", details = "Removed ${line.name}", lineId = line.lineId) }.onFailure { notice = it.message } }
                                    }.onFailure { notice = it.message ?: "Cannot remove item with current discount/adjustment." }
                                }) { Text("Remove", maxLines = 1, softWrap = false) }
                            }
                            }
                        }
                    }
                    item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            if (bill.lines.isNotEmpty() || draftHasContent) {
                                notice = "Save or finish the current bill before starting a new bill."
                                return@TextButton
                            }
                            bill = Bill()
                            selectedBillLineId = null
                            shopName = "KUBERR KIRANA"
                            itemName = ""
                            quantity = ""
                            selectedUnit = null
                            priceText = ""
                            pendingProductConfirmation = false
                            voiceDraftActive = false
                            draftSpokenText = null
                            draftLineTotalPaise = null
                            lineTotalText = ""
                            lineTotalConfirmed = false
                            voiceTranscript = ""
                            voicePreview = null
                            correctingLineId = null
                            captureGuard.invalidate()
                            if (voiceListening) voiceSession.cancelListening()
                            voiceListening = false
                            voiceProcessing = false
                            voiceMessage = null
                            discountText = ""
                            adjustmentText = ""
                            notice = null
                        }) { Text(billingText(displayLanguage, "new_bill"), maxLines = 1, softWrap = false) }
                        Box {
                            TextButton(onClick = { showResume = true }) { Text("${billingText(displayLanguage, "resume")} (${openBills.size})", maxLines = 1, softWrap = false) }
                            DropdownMenu(expanded = showResume, onDismissRequest = { showResume = false }) {
                                openBills.forEach { saved ->
                                    DropdownMenuItem(text = { Text(saved.billNumber) }, onClick = {
                                        showResume = false
                                        scope.launch { repository.load(saved.id)?.let {
                                            bill = it.bill
                                            shopName = it.header.shopName
                                            discountText = it.bill.discountPaise.toRupeesText()
                                            adjustmentText = it.bill.adjustmentPaise.toSignedRupeesText()
                                        } }
                                    })
                                }
                                if (openBills.isEmpty()) DropdownMenuItem(text = { Text("No unfinished bills") }, onClick = { showResume = false })
                            }
                        }
                        Box {
                            TextButton(onClick = { showHistory = true }) { Text("History", maxLines = 1, softWrap = false) }
                            DropdownMenu(expanded = showHistory, onDismissRequest = { showHistory = false }) {
                                history.take(30).forEach { saved ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${saved.billNumber} · ${saved.status}" +
                                                    if (saved.status == "COMPLETED" && saved.balanceDuePaise > 0)
                                                        " · Due ${saved.balanceDuePaise.formatRupees()}" else "",
                                            )
                                        },
                                        onClick = {
                                            showHistory = false
                                            if (saved.status == "COMPLETED" && saved.balanceDuePaise > 0) {
                                                creditCollectionBill = saved
                                                creditCollectionAmount = ""
                                                creditCollectionMode = PaymentMode.CASH
                                                creditCollectionVoiceSummary = null
                                            } else scope.launch {
                                                repository.load(saved.id)?.let { savedBill ->
                                                    runCatching {
                                                        when (savedBill.header.status) {
                                                            "COMPLETED" -> savedBill.bill.toReceipt(saved.billNumber, savedBill.payments, savedBill.header.createdAt, savedBill.header.shopName)
                                                            "OPEN" -> savedBill.bill.toUnpaidDraftReceipt(saved.billNumber, savedBill.header.shopName, savedBill.header.createdAt)
                                                            else -> error("Cancelled bills cannot be issued as receipts.")
                                                        }
                                                    }.onSuccess { savedReceipt ->
                                                        bill = savedBill.bill
                                                        shopName = savedBill.header.shopName
                                                        receipt = savedReceipt
                                                    }.onFailure { error ->
                                                        notice = error.message ?: "This bill needs confirmed prices before it can be shared."
                                                    }
                                                }
                                            }
                                        },
                                    )
                                }
                                if (history.isEmpty()) DropdownMenuItem(text = { Text("No saved bills") }, onClick = { showHistory = false })
                            }
                        }
                    }
                    }
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("DISCOUNT & ADJUSTMENT", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(discountText, { discountText = it }, label = { Text("Discount (₹)") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                                    OutlinedTextField(adjustmentText, { adjustmentText = it }, label = { Text("Adjustment / return (₹)") }, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                                }
                                OutlinedButton(onClick = {
                                    val discount = runCatching { parseRupeesPaise(discountText) ?: 0L }.getOrElse { notice = it.message; return@OutlinedButton }
                                    val adjustment = runCatching { parseSignedRupeesPaise(adjustmentText) }.getOrElse { notice = it.message; return@OutlinedButton }
                                    runCatching {
                                        require(discount <= bill.subtotalPaise) { "Discount cannot exceed currently priced subtotal" }
                                        bill.copy(discountPaise = discount, adjustmentPaise = adjustment)
                                    }.onSuccess { changed ->
                                        bill = changed
                                        scope.launch { runCatching { repository.save(changed, shopName = shopName, details = "Totals adjusted") }.onFailure { notice = it.message } }
                                        notice = "Bill totals saved."
                                    }.onFailure { notice = it.message }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Apply discount and adjustment", maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                    if (bill.removedLines.isNotEmpty()) {
                        item { Text("REMOVED ITEMS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary) }
                        items(bill.removedLines, key = { "removed-${it.lineId}" }) { removed ->
                            Card(Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${removed.name} · ${removed.quantity} ${removed.unit.label}", modifier = Modifier.weight(1f))
                                    TextButton(onClick = {
                                        runCatching { bill.restore(removed.lineId) }.onSuccess { updated ->
                                            bill = updated
                                            scope.launch {
                                                runCatching {
                                                    repository.save(updated, shopName = shopName, eventType = "ITEM_RESTORED", details = "Restored ${removed.name}", lineId = removed.lineId)
                                                }.onFailure { notice = "Could not restore item: ${it.message}" }
                                            }
                                            notice = "Item restored. Confirm its price before checkout if needed."
                                        }.onFailure { notice = it.message ?: "Could not restore item." }
                                    }) { Text("Restore", maxLines = 1, softWrap = false) }
                                }
                            }
                        }
                    }
                }

                notice?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp))
                }
                voiceAdditionHistory.latestExisting(bill.lines.map { it.lineId }.toSet())?.let { lastVoiceId ->
                    bill.lines.singleOrNull { it.lineId == lastVoiceId }?.let { lastVoiceLine ->
                    TextButton(onClick = {
                        captureGuard.invalidate()
                        correctingLineId = null
                        voiceSession.cancelListening()
                        voiceListening = false
                        voiceProcessing = false
                        runCatching { bill.remove(lastVoiceLine.lineId) }.onSuccess { updated ->
                            bill = updated
                            pendingVoiceIds = pendingVoiceIds - lastVoiceLine.lineId
                            voiceAdditionHistory.consume(lastVoiceLine.lineId)
                            scope.launch { runCatching { repository.save(updated, shopName = shopName, eventType = "VOICE_ITEM_UNDONE", details = "Undo voice add ${lastVoiceLine.name}", lineId = lastVoiceLine.lineId) }.onFailure { notice = it.message } }
                            notice = "Removed ${lastVoiceLine.name}."
                        }.onFailure { notice = it.message }
                    }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("Undo last voice item", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF3F6))) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("BILL TOTAL · ${bill.lines.size} items", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                        Text(
                            bill.payablePaise?.formatRupees() ?: "PRICE REQUIRED",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text("Subtotal ${bill.subtotalPaise.formatRupees()} · Discount ${bill.discountPaise.formatRupees()} · Adjustment ${bill.adjustmentPaise.toSignedRupeesText()}", style = MaterialTheme.typography.bodySmall)
                        if (bill.lines.any { it.priceStatus == PriceStatus.PRICE_REQUIRED }) {
                            Text("${bill.lines.count { it.priceStatus == PriceStatus.PRICE_REQUIRED }} item(s) need a seller-confirmed price", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (draftHasContent) notice = "Finish or clear the active item before saving. Its current fields remain on screen."
                            else if (bill.lines.isEmpty()) notice = "Add an item before saving the bill."
                            else scope.launch {
                                runCatching { repository.save(bill, shopName = shopName, details = "Draft saved") }
                                    .onSuccess { notice = "Bill saved on this device." }
                                    .onFailure { notice = it.message ?: "Could not save bill." }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(billingText(displayLanguage, "save_bill").uppercase(), maxLines = 1, softWrap = false, fontSize = 12.sp) }
                    Button(
                        onClick = {
                            if (draftHasContent) notice = "Finish or clear the active item before sharing the bill."
                            else scope.launch {
                                runCatching {
                                    val draft = bill.toUnpaidDraftReceipt("DRAFT-${bill.id.take(8).uppercase()}", shopName)
                                    shareReceipt(context, draft, null)
                                }.onFailure { notice = it.message ?: "Could not open bill sharing." }
                            }
                        },
                        enabled = bill.lines.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                    ) { Text(billingText(displayLanguage, "whatsapp_share").uppercase(), maxLines = 1, softWrap = false, fontSize = 12.sp) }
                }
                Button(
                    onClick = { if (draftHasContent) notice = "Finish or clear the active item before checkout." else checkoutOpen = true },
                    enabled = !draftHasContent && bill.lines.isNotEmpty() && bill.payablePaise != null,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(billingText(displayLanguage, "checkout"), maxLines = 1, softWrap = false) }
                } else {
                    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (selectedPage) {
                            2 -> {
                                Text(billingText(displayLanguage, "print_page"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Choose a saved bill to open its receipt, create a PDF or print it.", style = MaterialTheme.typography.bodySmall)
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(history.filter { it.status == "COMPLETED" }, key = { it.id }) { saved ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text("${saved.billNumber} · ${saved.shopName}", Modifier.weight(1f), maxLines = 1)
                                            TextButton(onClick = {
                                                scope.launch {
                                                    val loaded = repository.load(saved.id)
                                                    if (loaded == null) notice = "Saved bill could not be loaded."
                                                    else runCatching { loaded.bill.toReceipt(saved.billNumber, loaded.payments, saved.createdAt, saved.shopName) }
                                                        .onSuccess { bill = loaded.bill; shopName = saved.shopName; receipt = it }
                                                        .onFailure { notice = it.message ?: "Receipt needs confirmed prices." }
                                                }
                                            }) { Text("Open receipt") }
                                        }
                                    }
                                }
                            }
                            3 -> {
                                Text(billingText(displayLanguage, "saved_bills"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(openBills, key = { it.id }) { saved ->
                                        TextButton(onClick = {
                                            scope.launch { repository.load(saved.id)?.let { bill = it.bill; shopName = it.header.shopName; selectedPage = 1 } }
                                        }, modifier = Modifier.fillMaxWidth()) { Text("Resume ${saved.billNumber} · ${saved.shopName}", maxLines = 1) }
                                    }
                                    items(history, key = { "history-${it.id}" }) { saved ->
                                        TextButton(onClick = {
                                            scope.launch {
                                                val loaded = repository.load(saved.id)
                                                if (loaded == null) notice = "Saved bill could not be loaded."
                                                else {
                                                    bill = loaded.bill
                                                    shopName = saved.shopName
                                                    if (saved.status == "COMPLETED") runCatching { loaded.bill.toReceipt(saved.billNumber, loaded.payments, saved.createdAt, saved.shopName) }
                                                        .onSuccess { receipt = it }
                                                        .onFailure { notice = it.message ?: "Receipt needs confirmed prices." }
                                                }
                                            }
                                        }, modifier = Modifier.fillMaxWidth()) { Text("${saved.billNumber} · ${saved.status} · ${saved.shopName}", maxLines = 1) }
                                    }
                                }
                            }
                            else -> {
                                Text("Offline licence", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    licenseStatus,
                                    color = if (licenseStatusIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text("Installation ID", style = MaterialTheme.typography.labelMedium)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(installationId, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = {
                                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("KUBERR KIRANA installation ID", installationId))
                                        notice = "Installation ID copied."
                                    }) { Text("Copy ID") }
                                }
                                OutlinedTextField(
                                    value = activationKey,
                                    onValueChange = { activationKey = it },
                                    label = { Text("Paste offline licence key") },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 2,
                                    maxLines = 3,
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = ownerPublicKey.isNotBlank() && activationKey.isNotBlank(),
                                        onClick = {
                                            val now = System.currentTimeMillis()
                                            val lastSeen = appPreferences.getLong("license-last-seen", 0L)
                                            if (!LicenseClockGuard.isClockAcceptable(now, lastSeen)) {
                                                licenseStatus = "Device date moved backwards. Correct the date before activating."
                                                licenseStatusIsError = true
                                            } else when (val result = OfflineLicenseVerifier.verify(activationKey.trim(), ownerPublicKey, installationId, now)) {
                                                is LicenseVerification.Valid -> {
                                                    appPreferences.edit()
                                                        .putString("offline-license-key", activationKey.trim())
                                                        .putLong("license-last-seen", LicenseClockGuard.nextLastSeen(now, lastSeen))
                                                        .apply()
                                                    licenseStatus = "Activated · ${result.license.term.name.replace('_', ' ')}"
                                                    licenseStatusIsError = false
                                                    notice = "Offline licence activated on this device."
                                                }
                                                is LicenseVerification.Rejected -> {
                                                    licenseStatus = "Key rejected: ${result.reason.name.lowercase().replace('_', ' ')}"
                                                    licenseStatusIsError = true
                                                }
                                            }
                                        },
                                    ) { Text("Activate") }
                                    OutlinedButton(onClick = {
                                        activationKey = ""
                                        appPreferences.edit().remove("offline-license-key").apply()
                                        licenseStatus = "Licence key removed from this device."
                                        licenseStatusIsError = false
                                    }) { Text("Clear key") }
                                }
                                if (ownerPublicKey.isBlank()) {
                                    Text(
                                        "Activation is intentionally disabled until the owner's public key is installed in this build. Existing billing remains available; no records are locked or deleted.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                HorizontalDivider()
                                Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Display language and voice input model are selected independently.", style = MaterialTheme.typography.bodySmall)
                                Text("Choose the language you will speak while billing:", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                val voiceModelChangeEnabled = !voiceListening && !voicePreparing && !voiceProcessing && !queuedVoicePending
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(
                                        selected = selectedVoiceModelId == OfflineSpeechModels.SHRUTI_NEEDLE_ID,
                                        onClick = {
                                            if (voiceModelChangeEnabled) {
                                                selectedVoiceModelId = OfflineSpeechModels.SHRUTI_NEEDLE_ID
                                                voiceTranscript = ""
                                                voiceMessage = "Shruti Kannada selected. Offline Kannada + English recognition; review each item before Apply."
                                            }
                                        },
                                        enabled = voiceModelChangeEnabled,
                                        label = { Text("ಕನ್ನಡ · Shruti Kannada (default, offline)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    FilterChip(
                                        selected = selectedVoiceModelId == OfflineSpeechModels.KANNADA_INDICCONFORMER_ID,
                                        onClick = {
                                            if (voiceModelChangeEnabled) {
                                                selectedVoiceModelId = OfflineSpeechModels.KANNADA_INDICCONFORMER_ID
                                                voiceTranscript = ""
                                                voiceMessage = "Kannada offline model selected. Recognition is experimental; please review every result."
                                            }
                                        },
                                        enabled = voiceModelChangeEnabled,
                                        label = { Text("ಕನ್ನಡ · Kannada (experimental, offline)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    FilterChip(
                                        selected = selectedVoiceModelId == OfflineSpeechModels.HINDI_VOSK_ID,
                                        onClick = {
                                            if (voiceModelChangeEnabled) {
                                                selectedVoiceModelId = OfflineSpeechModels.HINDI_VOSK_ID
                                                voiceTranscript = ""
                                                voiceMessage = "Hindi offline model selected."
                                            }
                                        },
                                        enabled = voiceModelChangeEnabled,
                                        label = { Text("हिन्दी · Hindi (offline)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    FilterChip(
                                        selected = selectedVoiceModelId == OfflineSpeechModels.ENGLISH_VOSK_ID,
                                        onClick = {
                                            if (voiceModelChangeEnabled) {
                                                selectedVoiceModelId = OfflineSpeechModels.ENGLISH_VOSK_ID
                                                voiceTranscript = ""
                                                voiceMessage = "Indian English offline model selected."
                                            }
                                        },
                                        enabled = voiceModelChangeEnabled,
                                        label = { Text("English · Indian English (offline)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    FilterChip(
                                        selected = false,
                                        onClick = {},
                                        enabled = false,
                                        label = { Text("ಕನ್ನಡ · Vaani FastConformer (access required, not installed)") },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Text(
                                    when (selectedVoiceModelId) {
                                        OfflineSpeechModels.SHRUTI_NEEDLE_ID -> "Selected: Shruti Kannada. Offline Kannada + English streaming; ARM64 only. Verify every transcript and price."
                                        OfflineSpeechModels.KANNADA_INDICCONFORMER_ID -> "Selected: Kannada IndicConformer. Experimental fallback; model pack/runtime availability must be verified."
                                        OfflineSpeechModels.HINDI_VOSK_ID -> "Selected: Hindi Vosk small. Works offline after the model is installed."
                                        else -> "Selected: Indian English Vosk small. Works offline after the model is installed."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Voice model availability in this APK", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("Hindi · Vosk small — bundled offline model (44.5 MB compressed); ready after first model preparation.", style = MaterialTheme.typography.bodySmall)
                                        Text("Kannada · Shruti — default offline engine; 29.7 MB model and ARM64 Needle runtime are bundled and checksum-verified during CI build. Kannada-English mixed speech is supported; Vijayapura device accuracy still needs testing.", style = MaterialTheme.typography.bodySmall)
                                        Text("Kannada · IndicConformer — experimental fallback; separate 140 MB acoustic model path, not the default.", style = MaterialTheme.typography.bodySmall)
                                        Text("Indian English · Vosk small — selectable, but its model archive is not bundled in this repository build; recognition requires the model pack.", style = MaterialTheme.typography.bodySmall)
                                        Text("Vaani FastConformer Kannada remains gated/unavailable. Hindi Vosk stays available as the existing fallback. Urdu is not supported.", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                if (!voiceModelChangeEnabled) Text("Finish or cancel the current voice capture and review queued results before changing the model.", style = MaterialTheme.typography.bodySmall)
                                Text(billingText(displayLanguage, "catalogue"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(billingText(displayLanguage, "no_catalogue"), style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(
                                    value = catalogueName,
                                    onValueChange = { catalogueName = it },
                                    label = { Text(billingText(displayLanguage, "product_name")) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f)) {
                                        OutlinedButton(onClick = { catalogueUnitExpanded = true }, modifier = Modifier.fillMaxWidth()) { Text("${billingText(displayLanguage, "unit")}: ${catalogueUnit.label}") }
                                        DropdownMenu(expanded = catalogueUnitExpanded, onDismissRequest = { catalogueUnitExpanded = false }) {
                                            MeasureUnit.entries.forEach { unit -> DropdownMenuItem(text = { Text(unit.label) }, onClick = { catalogueUnit = unit; if ((unit == MeasureUnit.GRAM && catalogueRateBasis == RateUnitBasis.PER_LITRE) || (unit == MeasureUnit.MILLILITRE && catalogueRateBasis == RateUnitBasis.PER_KILOGRAM) || (unit != MeasureUnit.GRAM && unit != MeasureUnit.MILLILITRE)) catalogueRateBasis = RateUnitBasis.PER_SELECTED_UNIT; catalogueUnitExpanded = false }) }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = catalogueRate,
                                        onValueChange = { catalogueRate = it },
                                        label = { Text(billingText(displayLanguage, "default_rate")) },
                                        modifier = Modifier.weight(1f),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                    )
                                    Button(onClick = {
                                        val rate = runCatching { parseRupeesPaise(catalogueRate) }.getOrElse {
                                            catalogueNotice = it.message ?: "Enter a valid seller rate."
                                            return@Button
                                        }
                                        if (rate == null) catalogueNotice = "Enter a seller-confirmed default rate."
                                        else scope.launch {
                                            runCatching { repository.saveCatalogueProduct(catalogueName, catalogueUnit, rate, catalogueRateBasis) }
                                                .onSuccess {
                                                    catalogueNotice = "Product saved in the catalogue."
                                                    catalogueName = ""
                                                    catalogueRate = ""
                                                }
                                                .onFailure { catalogueNotice = it.message ?: "Product could not be saved." }
                                        }
                                    }) { Text(billingText(displayLanguage, "save")) }
                                }
                                if (catalogueUnit == MeasureUnit.GRAM || catalogueUnit == MeasureUnit.MILLILITRE) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Default rate basis", style = MaterialTheme.typography.bodySmall)
                                        Box {
                                            TextButton(onClick = { catalogueRateBasisExpanded = true }) { Text(when (catalogueRateBasis) { RateUnitBasis.PER_KILOGRAM -> "₹/kg"; RateUnitBasis.PER_LITRE -> "₹/L"; else -> if (catalogueUnit == MeasureUnit.GRAM) "₹/g" else "₹/ml" }) }
                                            DropdownMenu(expanded = catalogueRateBasisExpanded, onDismissRequest = { catalogueRateBasisExpanded = false }) {
                                                DropdownMenuItem(text = { Text(if (catalogueUnit == MeasureUnit.GRAM) "₹/g" else "₹/ml") }, onClick = { catalogueRateBasis = RateUnitBasis.PER_SELECTED_UNIT; catalogueRateBasisExpanded = false })
                                                DropdownMenuItem(text = { Text(if (catalogueUnit == MeasureUnit.GRAM) "₹/kg" else "₹/L") }, onClick = { catalogueRateBasis = if (catalogueUnit == MeasureUnit.GRAM) RateUnitBasis.PER_KILOGRAM else RateUnitBasis.PER_LITRE; catalogueRateBasisExpanded = false })
                                            }
                                        }
                                    }
                                }
                                catalogueNotice?.let { Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall) }
                                Text("Saved products: ${catalogue.size}", style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(
                                    value = catalogueSearch,
                                    onValueChange = { catalogueSearch = it },
                                    label = { Text(billingText(displayLanguage, "search_products")) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    items(catalogue.filter { it.name.contains(catalogueSearch, ignoreCase = true) }, key = { it.id }) { product ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text("${product.name} · ${MeasureUnit.valueOf(product.unit).label} · ${product.defaultRatePaise.formatRupees()}", Modifier.weight(1f), maxLines = 1)
                                            TextButton(onClick = {
                                                catalogueName = product.name
                                                catalogueUnit = MeasureUnit.valueOf(product.unit)
                                                catalogueRate = product.defaultRatePaise.toRupeesText()
                                            }) { Text("Edit") }
                                        }
                                    }
                                }
                            }
                        }
                        notice?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }

    creditCollectionBill?.let { selected ->
        AlertDialog(
            onDismissRequest = {
                if (!creditCollectionBusy) {
                    cancelBalancePaymentVoiceCapture()
                    creditCollectionBill = null
                    creditCollectionVoiceSummary = null
                    pendingBalanceVoicePermissionBillId = null
                    voiceTranscript = ""
                    voiceMessage = null
                }
            },
            title = { Text("Receive balance · ${selected.billNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Outstanding: ${selected.balanceDuePaise.formatRupees()}")
                    if (voicePreparing) Text("Preparing the offline recognizer…", style = MaterialTheme.typography.bodySmall)
                    else if (voiceListening) Text("Listening on this device. Tap Stop voice when finished.", style = MaterialTheme.typography.bodySmall)
                    else if (voiceProcessing) Text("Processing speech on this device…", style = MaterialTheme.typography.bodySmall)
                    creditCollectionVoiceSummary?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
                    if (voiceTranscript.isNotBlank()) Text("Heard: $voiceTranscript", style = MaterialTheme.typography.bodySmall)
                    voiceMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    OutlinedButton(
                        enabled = !voicePreparing && !voiceProcessing && !creditCollectionBusy,
                        onClick = {
                            if (voiceListening) {
                                val stopped = runCatching { voiceSession.stopListening() }
                                voiceListening = false
                                voiceProcessing = stopped.isSuccess
                                if (stopped.isFailure) {
                                    cancelBalancePaymentVoiceCapture()
                                    voiceMessage = VoiceCaptureMessages.RECORDING_FAILED
                                } else {
                                    voiceMessage = "Finishing the offline recording…"
                                }
                            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startBalancePaymentVoiceCapture(selected)
                            } else {
                                pendingBalanceVoicePermissionBillId = selected.id
                                balanceMicrophonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    ) { Text(
                        when {
                            voiceListening -> "Stop voice"
                            voicePreparing -> "Preparing…"
                            voiceProcessing -> "Processing…"
                            else -> "Speak amount + payment mode"
                        },
                        maxLines = 1, softWrap = false,
                    ) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.OTHER).forEach { candidate ->
                            FilterChip(selected = creditCollectionMode == candidate, onClick = {
                                if (voiceListening || voicePreparing || voiceProcessing) cancelBalancePaymentVoiceCapture()
                                creditCollectionMode = candidate
                                creditCollectionVoiceSummary = null
                            }, label = { Text(candidate.name) })
                        }
                    }
                    OutlinedTextField(
                        value = creditCollectionAmount,
                        onValueChange = {
                            if (voiceListening || voicePreparing || voiceProcessing) cancelBalancePaymentVoiceCapture()
                            creditCollectionAmount = it
                            creditCollectionVoiceSummary = null
                        },
                        label = { Text("Amount actually received (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                    )
                    Text("This records a collection against existing credit. It does not change the original bill total.")
                }
            },
            confirmButton = {
                TextButton(enabled = !creditCollectionBusy && !voicePreparing && !voiceListening && !voiceProcessing, onClick = {
                    val amountPaise = runCatching { parseRupeesPaise(creditCollectionAmount) }
                        .getOrElse { notice = it.message; null }
                    if (amountPaise == null || amountPaise <= 0L) notice = "Enter a valid amount received."
                    else if (amountPaise > selected.balanceDuePaise) notice = "Received amount cannot exceed the outstanding balance."
                    else {
                        creditCollectionBusy = true
                        scope.launch {
                            runCatching {
                                repository.recordCreditCollection(selected.id, creditCollectionMode, amountPaise, "Balance payment received by ${creditCollectionMode.name}")
                            }.onSuccess { remaining ->
                                notice = if (remaining == 0L) "Balance fully paid." else "Payment saved. Remaining balance: ${remaining.formatRupees()}."
                                cancelBalancePaymentVoiceCapture()
                                creditCollectionBill = null
                                creditCollectionVoiceSummary = null
                            }.onFailure { notice = it.message ?: "Could not save balance payment." }
                            creditCollectionBusy = false
                        }
                    }
                }) { Text(if (creditCollectionBusy) "Saving…" else "Confirm received") }
            },
            dismissButton = { TextButton(enabled = !creditCollectionBusy, onClick = {
                cancelBalancePaymentVoiceCapture()
                creditCollectionBill = null
                creditCollectionVoiceSummary = null
                pendingBalanceVoicePermissionBillId = null
                voiceTranscript = ""
                voiceMessage = null
            }) { Text("Cancel") } },
        )
    }

    voicePreview?.let { preview ->
        val needsClarification = preview.command is VoiceBillingCommand.Clarify
        AlertDialog(
            onDismissRequest = { voicePreview = null },
            title = { Text(if (needsClarification) "Clarification needed" else "Confirm voice command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Transcript: ${voiceTranscript.ifBlank { "(empty)" }}")
                    Text(preview.summary)
                    if (!needsClarification && (preview.command is VoiceBillingCommand.AddItem || preview.command is VoiceBillingCommand.AddItems)) {
                        Text("No unstated price was added. Confirm seller prices for every item before checkout.", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (needsClarification) {
                        voiceMessage = preview.summary
                        voicePreview = null
                    } else {
                        runCatching { applyConfirmedVoiceCommand(bill, preview.command, selectedBillLineId, preview.targetLineId, preview.targetBillId) }
                            .onSuccess { updated ->
                                bill = updated
                                voicePreview = null
                                val details = when (val command = preview.command) {
                                    is VoiceBillingCommand.AddItem -> "Voice added ${command.name} without a price"
                                    is VoiceBillingCommand.AddItems -> "Voice added ${command.items.size} reviewed items; prices are required"
                                    is VoiceBillingCommand.SetPreviousQuantity -> "Voice changed previous item quantity to ${command.quantity}"
                                    is VoiceBillingCommand.SetPreviousUnit -> "Voice changed previous item unit to ${command.unit.label}"
                                    is VoiceBillingCommand.SetPreviousRate -> "Voice changed previous item rate to ₹${command.ratePaise.toRupeesText()}"
                                    is VoiceBillingCommand.SetPreviousLineTotal -> "Voice changed previous item line total to ₹${command.totalPaise.toRupeesText()}"
                                    VoiceBillingCommand.RemovePrevious -> "Voice removed previous item"
                                    VoiceBillingCommand.RestorePrevious -> "Voice restored previous item"
                                    is VoiceBillingCommand.SetBillDiscount -> "Voice set bill discount to ₹${command.amountPaise.toRupeesText()}"
                                    is VoiceBillingCommand.SetBillAdjustment -> "Voice set bill adjustment to ₹${command.amountPaise.toSignedRupeesText()}"
                                    is VoiceBillingCommand.RecordBalancePayment -> "Balance payment voice proposal (confirmation is handled separately)"
                                    is VoiceBillingCommand.Clarify -> command.message
                                }
                                scope.launch {
                                    runCatching { repository.save(updated, shopName = shopName, eventType = "VOICE_COMMAND_APPLIED", details = details) }
                                        .onSuccess {
                                            notice = if (preview.command is VoiceBillingCommand.AddItem || preview.command is VoiceBillingCommand.AddItems)
                                                "Voice item group added. Seller-confirmed prices are required before checkout."
                                            else "Voice command applied and saved on this device."
                                        }
                                        .onFailure { notice = "Voice change is on screen but could not be saved: ${it.message}" }
                                }
                            }
                            .onFailure { voiceMessage = it.message ?: "Could not apply this command."; voicePreview = null }
                    }
                }) { Text(if (needsClarification) "Got it" else "Confirm") }
            },
            dismissButton = { TextButton(onClick = { voicePreview = null }) { Text("Cancel") } },
        )
    }

    editLine?.let { line ->
        EditLineDialog(line, onDismiss = { correctingLineId = null; editLine = null }, onSave = { changed ->
            correctingLineId = null
            captureGuard.invalidate()
            if (voiceListening) voiceSession.cancelListening()
            voiceListening = false
            voiceProcessing = false
            runCatching { bill.replace(changed) }.onSuccess { updated ->
                bill = updated
                editLine = null
                scope.launch { runCatching { repository.save(updated, shopName = shopName, eventType = "ITEM_EDITED", details = "Edited ${changed.name}") }.onFailure { notice = it.message } }
            }.onFailure { notice = it.message ?: "Item edit is invalid." }
        })
    }
}

internal data class VoiceDraftSnapshot(
    val itemName: String,
    val quantity: String,
    val unit: MeasureUnit?,
    val priceText: String,
    val lineTotalPaise: Long?,
    val lineTotalText: String,
    val lineTotalConfirmed: Boolean,
    val pendingProductConfirmation: Boolean,
    val voiceDraftActive: Boolean,
    val spokenText: String?,
    val activeCell: String,
    val stagedQueuedResultId: Long?,
    val correctingLineId: String?,
) {
    fun restoreCorrectionTarget(restore: (String?) -> Unit) = restore(correctingLineId)
}

@Composable
private fun EditLineDialog(line: BillLine, onDismiss: () -> Unit, onSave: (BillLine) -> Unit) {
    var name by remember(line.lineId) { mutableStateOf(line.name) }
    var quantity by remember(line.lineId) { mutableStateOf(line.quantity.toString()) }
    var price by remember(line.lineId) { mutableStateOf((line.unitPricePaise ?: line.lineTotalPaise)?.toRupeesText() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit bill item") },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, label = { Text("Item wording") })
                OutlinedTextField(quantity, { quantity = it }, label = { Text("Quantity") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(price, { price = it }, label = { Text(if (line.priceBasis == PriceBasis.LINE_TOTAL) "Confirmed line total (₹); blank = required" else if (line.rateUnitBasis == RateUnitBasis.PER_KILOGRAM) "Confirmed rate (₹/kg); blank = required" else if (line.rateUnitBasis == RateUnitBasis.PER_LITRE) "Confirmed rate (₹/L); blank = required" else "Confirmed unit rate (₹); blank = required") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = {
            val q = quantity.toLongOrNull()
            val cents = runCatching { parseRupeesPaise(price) }.getOrElse { error = it.message; return@TextButton }
            if (name.isBlank() || q == null || q <= 0) error = "Enter a name and positive quantity."
            else onSave(line.copy(
                name = name.trim(), quantity = q,
                unitPricePaise = if (line.priceBasis == PriceBasis.LINE_TOTAL || cents == null) null else cents,
                lineTotalPaise = if (line.priceBasis == PriceBasis.LINE_TOTAL) cents else null,
                priceStatus = if (cents == null) PriceStatus.PRICE_REQUIRED else PriceStatus.CONFIRMED,
                priceBasis = if (line.priceBasis == PriceBasis.LINE_TOTAL && cents != null) PriceBasis.LINE_TOTAL else PriceBasis.UNIT_RATE,
            ))
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun isLikelyProductOnly(text: String): Boolean {
    val normalized = text.trim().lowercase()
    if (normalized.isBlank()) return false
    val commandWords = listOf("previous", "remove", "delete", "restore", "quantity", "rate", "price", "total", "amount", "दर", "ದರ", "ಒಟ್ಟು", "ಕಳೆದ", "ಹಿಂದಿನ", "पिछले", "हटाओ", "वापस")
    if (commandWords.any { normalized.contains(it) }) return false
    val units = listOf("kilogram", "kilo", "kg", "gram", "grams", "packet", "packets", "litre", "liter", "litre", "ml", "piece", "pieces", "dozen", "किलो", "ग्राम", "पैकेट", "लीटर", "ಕಿಲೋ", "ಗ್ರಾಂ", "ಪ್ಯಾಕೆಟ್", "ಲಿಟರ್", "ಪೀಸ್")
    return units.none { Regex("(?<![\\p{L}])${Regex.escape(it)}(?![\\p{L}])").containsMatchIn(normalized) }
}

@Composable
private fun CheckoutPanel(bill: Bill, onCancel: () -> Unit, onComplete: (List<Payment>, Boolean) -> Unit) {
    var mode by remember { mutableStateOf(PaymentMode.CASH) }
    var amount by remember { mutableStateOf("") }
    var payments by remember { mutableStateOf(emptyList<Payment>()) }
    var allowCredit by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Text("Checkout", style = MaterialTheme.typography.headlineSmall)
    Text("Payable: ${bill.payablePaise?.formatRupees() ?: "PRICE REQUIRED"}")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.OTHER).forEach { candidate ->
            FilterChip(selected = mode == candidate, onClick = { mode = candidate }, label = { Text(candidate.name) })
        }
    }
    OutlinedTextField(amount, { amount = it }, label = { Text("Amount received (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
    Button(onClick = {
    runCatching { parseRupeesPaise(amount) ?: throw IllegalArgumentException("Enter amount received") }.onSuccess { cents ->
            runCatching { Payment(mode, cents) }.onSuccess { payments = payments + it; amount = ""; error = null }.onFailure { error = it.message }
        }.onFailure { error = it.message }
    }) { Text("Add payment") }
    payments.forEachIndexed { index, payment ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${payment.mode}: ${payment.amountPaise.formatRupees()}")
            TextButton(onClick = { payments = payments.filterIndexed { i, _ -> i != index } }) { Text("Remove") }
        }
    }
    val received = payments.fold(0L) { total, payment -> Math.addExact(total, payment.amountPaise) }
    val due = (bill.payablePaise ?: 0L) - received
    Text("Received: ${received.formatRupees()} · Balance: ${due.coerceAtLeast(0).formatRupees()}")
    Row {
        Checkbox(allowCredit, { allowCredit = it })
        Text("Record remaining balance as credit / khata")
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = { onComplete(payments, allowCredit) }, modifier = Modifier.fillMaxWidth()) { Text("Complete bill") }
    TextButton(onClick = onCancel) { Text("Back to bill") }
}

@Composable
private fun ReceiptPanel(
    receipt: Receipt,
    onBack: () -> Unit,
    onShare: (String?) -> Unit,
    onOpenWhatsApp: (String) -> Unit,
    onPrint: (Receipt, BluetoothDevice, Int) -> Unit,
    onNetworkPrint: (Receipt, String, Int, Int) -> Unit,
) {
    val context = LocalContext.current
    var phone by remember { mutableStateOf("") }
    var showPrinters by remember { mutableStateOf(false) }
    var paired by remember { mutableStateOf(emptyList<BluetoothDevice>()) }
    var widthDots by remember { mutableIntStateOf(384) }
    val savedNetworkConfig = remember(context) { NetworkEscPosPrinter.loadConfig(context) }
    var networkHost by remember { mutableStateOf(savedNetworkConfig.host) }
    var networkPort by remember { mutableStateOf(savedNetworkConfig.port.toString()) }
    var printerError by remember { mutableStateOf<String?>(null) }
    fun loadPrinters() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null) printerError = "Bluetooth is not available on this device."
        else runCatching { adapter.bondedDevices.toList() }.onSuccess {
            paired = it
            showPrinters = true
            if (it.isEmpty()) printerError = "Pair your thermal printer in Android Settings first."
        }.onFailure { printerError = it.message ?: "Cannot list paired printers." }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadPrinters() else printerError = "Nearby device permission is required to connect to a printer."
    }
    Text("Receipt · ${receipt.billNumber}", style = MaterialTheme.typography.headlineSmall)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) { item { Text(receipt.toDisplayString()) } }
    OutlinedTextField(phone, { phone = it }, label = { Text("Customer number (optional; no registration required)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
    Button(onClick = { onShare(phone.takeIf { it.isNotBlank() }) }, modifier = Modifier.fillMaxWidth()) { Text("Share PDF") }
    OutlinedButton(onClick = { onOpenWhatsApp(phone) }, enabled = phone.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Open chat in WhatsApp personal") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = widthDots == 384, onClick = { widthDots = 384 }, label = { Text("58 mm") })
        FilterChip(selected = widthDots == 576, onClick = { widthDots = 576 }, label = { Text("80 mm") })
    }
    Button(onClick = {
        if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        else loadPrinters()
    }, modifier = Modifier.fillMaxWidth()) { Text("Select printer and print") }
    Text("Optional LAN / Wi-Fi thermal printer (raw ESC/POS TCP)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    OutlinedTextField(value = networkHost, onValueChange = { networkHost = it }, label = { Text("Printer IP address or hostname") }, placeholder = { Text("e.g. 192.168.1.50") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = networkPort, onValueChange = { networkPort = it.filter(Char::isDigit).take(5) }, label = { Text("TCP port (default 9100)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedButton(
        onClick = {
            val port = networkPort.toIntOrNull()
            if (networkHost.isBlank()) printerError = "Enter the printer IP address or hostname."
            else if (port == null || port !in 1..65535) printerError = "Enter a valid TCP port (1–65535)."
            else { printerError = null; onNetworkPrint(receipt, networkHost.trim(), port, widthDots) }
        },
        enabled = networkHost.isNotBlank() && networkPort.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Print over LAN / Wi-Fi") }
    Text("Supports raw ESC/POS TCP only (normally port 9100). Not IPP, AirPrint or Mopria.", style = MaterialTheme.typography.bodySmall)
    printerError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    TextButton(onClick = onBack) { Text("Back") }
    if (showPrinters) AlertDialog(
        onDismissRequest = { showPrinters = false },
        title = { Text("Paired Bluetooth printers") },
        text = {
            Column { paired.forEach { device ->
                TextButton(onClick = { showPrinters = false; onPrint(receipt, device, widthDots) }) {
                    Text(runCatching { "${device.name} · ${device.address}" }.getOrDefault("Paired printer"))
                }
            } }
        },
        confirmButton = { TextButton(onClick = { showPrinters = false }) { Text("Cancel") } },
    )
}

private fun Receipt.toDisplayString(): String = buildString {
    appendLine("KUBERR KIRANA")
    if (shopName.isNotBlank() && shopName != "KUBERR KIRANA") appendLine(shopName)
    appendLine("Bill $billNumber"); appendLine(dateTime)
    items.forEach { appendLine("${it.name} — ${it.quantity} ${it.unitLabel} — ${it.amountPaise?.formatRupees() ?: "PRICE REQUIRED"}") }
    appendLine("Subtotal ${subtotalPaise.formatRupees()}")
    appendLine("Discount ${discountPaise.formatRupees()}")
    appendLine("Adjustment ${adjustmentPaise.formatRupees()}")
    appendLine("TOTAL ${totalPaise.formatRupees()}")
    payments.forEach { appendLine("${it.mode}: ${it.amountPaise.formatRupees()}") }
    appendLine("Amount received ${receivedPaise.formatRupees()}")
    appendLine("Balance due ${balanceDuePaise.formatRupees()}")
    appendLine("Thank you!")
    append("Developer: www.svanamsofts.com | Vijayapur | 6360953674")
}

private fun startOfflineVoiceRecording(
    recognizer: OfflineSpeechRecognizer,
    scope: kotlinx.coroutines.CoroutineScope,
    setPreparing: (Boolean) -> Unit,
    setListening: (Boolean) -> Unit,
    setProcessing: (Boolean) -> Unit,
    setMessage: (String?) -> Unit,
    isScreenActive: () -> Boolean,
    setCaptureId: (Long?) -> Unit = {},
    onFailure: () -> Unit = {},
) {
    scope.launch {
        setPreparing(true)
        val started = runCatching {
            recognizer.awaitIdle()
            recognizer.prepare()
            check(isScreenActive()) { "Recording did not start because the app moved to the background. Retry when KUBERR KIRANA is open." }
            recognizer.startListening { captureId -> setCaptureId(captureId) }
        }
        setPreparing(false)
        started.onSuccess {
            setProcessing(false)
            setListening(true)
            setMessage("${recognizer.descriptor.displayName} is listening offline.")
        }.onFailure { error ->
            setProcessing(false)
            setCaptureId(null)
            onFailure()
            setListening(false)
            setMessage(
                when (error) {
                    is SecurityException -> VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED
                    is IllegalStateException -> error.message?.takeIf(String::isNotBlank) ?: VoiceCaptureMessages.RECORDING_FAILED
                    else -> VoiceCaptureMessages.RECORDING_FAILED
                },
            )
        }
    }
}

private fun microphonePermissionDeniedMessage(): String = VoiceCaptureMessages.MICROPHONE_PERMISSION_DENIED

private suspend fun shareReceipt(context: android.content.Context, receipt: Receipt, customerPhone: String?) {
    val file = withContext(Dispatchers.IO) { ReceiptPdf.create(context, receipt) }
    val uri = ReceiptPdf.shareUri(context, file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Bill ${receipt.billNumber}")
        val recipient = customerPhone?.let { " Customer number: $it." }.orEmpty()
        putExtra(Intent.EXTRA_TEXT, "Bill ${receipt.billNumber}.$recipient Choose a recipient in WhatsApp or another app.")
        clipData = android.content.ClipData.newUri(context.contentResolver, "KUBERR KIRANA bill", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    withContext(Dispatchers.Main) { context.startActivity(Intent.createChooser(intent, "Share KUBERR KIRANA bill")) }
}

private suspend fun printReceipt(receipt: Receipt, device: BluetoothDevice, widthDots: Int) = withContext(Dispatchers.IO) {
    val adapter = BluetoothAdapter.getDefaultAdapter() ?: error("Bluetooth is not available on this device")
    val printer = BluetoothEscPosPrinter(adapter, widthDots)
    try { printer.connect(device); printer.print(receipt) } finally { printer.disconnect() }
}

private suspend fun printNetworkReceipt(
    context: android.content.Context,
    receipt: Receipt,
    host: String,
    port: Int,
    widthDots: Int,
) = withContext(Dispatchers.IO) {
    val config = NetworkPrinterConfig(host = host, port = port, widthDots = widthDots).validate().getOrThrow()
    NetworkEscPosPrinter(config).print(receipt).getOrThrow()
    NetworkEscPosPrinter.saveConfig(context, config)
}

private fun Long.toRupeesText(): String = "%d.%02d".format(this / 100, this % 100)
private fun Long.toSignedRupeesText(): String = java.math.BigDecimal.valueOf(this, 2).toPlainString()
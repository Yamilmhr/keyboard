// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.R
import helium314.keyboard.latin.ai.AiSessionManager
import helium314.keyboard.latin.ai.network.AiCallResult
import helium314.keyboard.latin.ai.network.AiTextClient
import helium314.keyboard.latin.ai.scan.DockerTriggerMode
import helium314.keyboard.latin.ai.scan.ObjectDetectionMode
import helium314.keyboard.latin.ai.scan.ScreenScanAccessibilityService
import helium314.keyboard.latin.ai.scan.ScreenScanCaptureCoordinator
import helium314.keyboard.latin.ai.scan.ScreenScanFloatingService
import helium314.keyboard.latin.ai.scan.ScreenScanStore
import helium314.keyboard.latin.ai.security.AiProviderConfig
import helium314.keyboard.latin.ai.security.AiProviderType
import helium314.keyboard.latin.ai.security.ByokKeyStore
import helium314.keyboard.latin.ai.snippets.SnippetManager
import helium314.keyboard.latin.utils.UncachedInputMethodManagerUtils
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.preferences.SwitchPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PLUGIN_PACKAGE = "org.heliboard.plugin.translator"
private const val PLUGIN_SERVICE = "org.heliboard.plugin.translator.LocalTranslateService"

private enum class HubStudioTab { NONE, SCAN, VOICE, TRANSLATOR, SNIPPETS }

private object HubPalette {
    val Canvas = Color(0xFF0D0F18)
    val HeaderTop = Color(0xFF1D2036)
    val HeaderBottom = Color(0xFF11131F)
    val StepperShell = Color(0xFF171A2A)
    val CardBg = Color(0xFF171923)
    val DrawerBg = Color(0xFF1B1E2C)
    val IconWell = Color(0xFF232638)
    val Border = Color(0xFF2B2F44)
    val BorderActive = Color(0xFF747BE8)
    val IndigoStart = Color(0xFF787FE8)
    val IndigoEnd = Color(0xFF5A61C9)
    val PendingStep = Color(0xFF232638)
    val MintBadge = Color(0xFF93F0A3)
    val MintDarkText = Color(0xFF0B2913)
    val EmeraldChipBg = Color(0xFF1C3828)
    val EmeraldChipBorder = Color(0xFF42A364)
    val SlateChipBg = Color(0xFF23273A)
    val TextPrimary = Color(0xFFF5F6FA)
    val TextMuted = Color(0xFF9BA1B8)
    val ErrorBg = Color(0xFF3E1B20)
    val ErrorText = Color(0xFFFFA8AD)
}

private fun isTranslatorPluginInstalled(context: Context): Boolean {
    val intent = Intent().setComponent(ComponentName(PLUGIN_PACKAGE, PLUGIN_SERVICE))
    return context.packageManager.resolveService(intent, 0) != null
}

@Composable
fun AiSettingsScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val keyStore = remember { ByokKeyStore(context) }
    val prefs = remember { context.prefs() }
    val snippetManager = remember { SnippetManager(context) }
    val imm = remember { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }

    var imeEnabled by remember { mutableStateOf(UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)) }
    var imeCurrent by remember { mutableStateOf(UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)) }
    var pluginInstalled by remember { mutableStateOf(isTranslatorPluginInstalled(context)) }
    var hasOverlayPermission by remember { mutableStateOf(ScreenScanStore.canDrawOverlays(context)) }
    var floatingScanEnabled by remember { mutableStateOf(ScreenScanStore.isFloatingEnabled(context)) }
    var accessibilityScanReady by remember { mutableStateOf(ScreenScanAccessibilityService.isAvailable()) }
    var pendingOverlayEnable by remember { mutableStateOf(false) }
    var dockerTriggerMode by remember { mutableStateOf(ScreenScanStore.getDockerTriggerMode(context)) }
    var objectDetectionMode by remember { mutableStateOf(ScreenScanStore.getObjectDetectionMode(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                imeEnabled = UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)
                imeCurrent = UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)
                pluginInstalled = isTranslatorPluginInstalled(context)
                hasOverlayPermission = ScreenScanStore.canDrawOverlays(context)
                accessibilityScanReady = ScreenScanAccessibilityService.isAvailable()
                if (pendingOverlayEnable && hasOverlayPermission) {
                    pendingOverlayEnable = false
                    floatingScanEnabled = true
                    ScreenScanStore.setFloatingEnabled(context, true)
                    ScreenScanFloatingService.syncServiceState(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var activeProvider by remember { mutableStateOf(keyStore.getActiveProvider()) }
    var apiKey by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).apiKey) }
    var baseUrl by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).baseUrl) }
    var model by remember(activeProvider) { mutableStateOf(keyStore.getConfig(activeProvider).model) }
    var showApiKey by remember { mutableStateOf(false) }
    var savedHasAnyKey by remember {
        mutableStateOf(AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() })
    }
    var expandCredentials by remember { mutableStateOf(!savedHasAnyKey) }

    var translateFallback by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, false)) }
    var whisperVoiceEnabled by remember { mutableStateOf(prefs.getBoolean(AiSessionManager.PREF_WHISPER_VOICE, true)) }
    var voiceLanguage by remember { mutableStateOf(prefs.getString(AiSessionManager.PREF_VOICE_LANGUAGE, "auto") ?: "auto") }
    var snippetsAutoExpand by remember { mutableStateOf(prefs.getBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, true)) }
    var snippetsList by remember { mutableStateOf(snippetManager.getAllSnippets()) }

    var activeStudioTab by remember { mutableStateOf(HubStudioTab.NONE) }
    var newSnippetShortcut by remember { mutableStateOf("") }
    var newSnippetExpansion by remember { mutableStateOf("") }
    var newSnippetLabel by remember { mutableStateOf("") }
    var showAddSnippet by remember { mutableStateOf(false) }

    var isTesting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val step1Ready = imeEnabled && imeCurrent
    val step2Ready = (hasOverlayPermission && floatingScanEnabled) || accessibilityScanReady
    val step3Ready = savedHasAnyKey || pluginInstalled
    val readinessCount = listOf(step1Ready, step2Ready, step3Ready).count { it }
    val scanActive = floatingScanEnabled && hasOverlayPermission

    val hubSwitchColors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF0A2411),
        checkedTrackColor = HubPalette.MintBadge,
        uncheckedThumbColor = HubPalette.TextMuted,
        uncheckedTrackColor = HubPalette.IconWell,
        uncheckedBorderColor = HubPalette.Border
    )
    val hubChipColors = FilterChipDefaults.filterChipColors(
        containerColor = HubPalette.IconWell,
        labelColor = HubPalette.TextMuted,
        selectedContainerColor = HubPalette.IndigoEnd,
        selectedLabelColor = Color.White
    )
    val hubFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = HubPalette.TextPrimary,
        unfocusedTextColor = HubPalette.TextPrimary,
        focusedBorderColor = HubPalette.IndigoStart,
        unfocusedBorderColor = HubPalette.Border,
        focusedLabelColor = Color(0xFFA7ADFF),
        unfocusedLabelColor = HubPalette.TextMuted,
        cursorColor = HubPalette.IndigoStart
    )

    fun toggleFloatingScan() {
        val next = !scanActive
        if (next && !ScreenScanStore.canDrawOverlays(context)) {
            pendingOverlayEnable = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        } else {
            floatingScanEnabled = next
            ScreenScanStore.setFloatingEnabled(context, next)
            ScreenScanFloatingService.syncServiceState(context)
        }
    }

    fun testAiConnection() {
        keyStore.saveConfig(activeProvider, apiKey, baseUrl, model)
        savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
        val cfg = AiProviderConfig(
            provider = activeProvider,
            apiKey = apiKey.trim(),
            baseUrl = baseUrl.trim().ifBlank { activeProvider.defaultBaseUrl },
            model = model.trim().ifBlank { activeProvider.defaultModel }
        )
        isTesting = true
        statusIsError = false
        statusMessage = context.getString(R.string.ai_testing_status, cfg.model)
        scope.launch {
            val res = AiTextClient().generate(cfg, "Connectivity test. Reply with OK.", "ping")
            isTesting = false
            when (res) {
                is AiCallResult.Success -> {
                    statusIsError = false
                    statusMessage = "${res.providerLabel}: ${res.text}"
                }
                is AiCallResult.Error -> {
                    statusIsError = true
                    statusMessage = res.message
                }
            }
        }
    }

    Scaffold(
        containerColor = HubPalette.Canvas,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(HubPalette.HeaderTop, HubPalette.HeaderBottom)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClickBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.spoken_description_action_previous),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = stringResource(R.string.ai_hub_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = HubPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (readinessCount == 3) HubPalette.EmeraldChipBg else HubPalette.IconWell,
                        border = BorderStroke(
                            1.dp,
                            if (readinessCount == 3) HubPalette.EmeraldChipBorder else HubPalette.Border
                        ),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { expandCredentials = !expandCredentials }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_assist),
                                contentDescription = null,
                                tint = if (readinessCount == 3) HubPalette.MintBadge else Color(0xFFA7ADFF),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "$readinessCount/3",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (readinessCount == 3) HubPalette.MintBadge else HubPalette.TextPrimary
                            )
                        }
                    }
                }
                HorizontalDivider(color = HubPalette.Border.copy(alpha = 0.7f), thickness = 1.dp)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 3-Step Segmented Readiness Pill Bar (matches MHRBoard Hub mockup)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = HubPalette.StepperShell,
                border = BorderStroke(1.dp, HubPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HubStepPill(
                        title = stringResource(R.string.ai_hub_step_1_short),
                        subtitle = when {
                            step1Ready -> stringResource(R.string.ai_hub_status_active)
                            !imeEnabled -> stringResource(R.string.ai_hub_status_enable)
                            else -> stringResource(R.string.ai_hub_status_select)
                        },
                        done = step1Ready,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = {
                            if (!imeEnabled) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            } else if (!imeCurrent) {
                                runCatching { imm.showInputMethodPicker() }
                                scope.launch {
                                    repeat(12) {
                                        delay(300L)
                                        imeEnabled = UncachedInputMethodManagerUtils.isThisImeEnabled(context, imm)
                                        imeCurrent = UncachedInputMethodManagerUtils.isThisImeCurrent(context, imm)
                                        if (imeCurrent) return@launch
                                    }
                                }
                            }
                        }
                    )

                    HubStepPill(
                        title = stringResource(R.string.ai_hub_step_2_short),
                        subtitle = if (step2Ready) stringResource(R.string.ai_hub_status_bubble)
                        else stringResource(R.string.ai_hub_status_grant),
                        done = step2Ready,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { toggleFloatingScan() }
                    )

                    HubStepPill(
                        title = stringResource(R.string.ai_hub_step_3_short),
                        subtitle = if (step3Ready) stringResource(R.string.ai_hub_status_ready)
                        else stringResource(R.string.ai_hub_status_setup),
                        done = step3Ready,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = {
                            if (!savedHasAnyKey) {
                                expandCredentials = true
                            } else if (pluginInstalled) {
                                context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)?.let { launch ->
                                    runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            } else {
                                expandCredentials = !expandCredentials
                            }
                        }
                    )
                }
            }

            // 2. 2x2 Studio Bento Grid - Row 1 (Screen Scan + Whisper Voice)
            val triggerMeta = stringResource(
                if (dockerTriggerMode == DockerTriggerMode.SECOND_LONG_PRESS) R.string.ai_scan_trigger_second_lp
                else R.string.ai_scan_trigger_single_tap
            )
            val detectMeta = when (objectDetectionMode) {
                ObjectDetectionMode.MLKIT_OFFLINE -> "ML Kit"
                ObjectDetectionMode.GEMINI_AI -> "Gemini"
                ObjectDetectionMode.MANUAL -> stringResource(R.string.ai_scan_object_manual)
            }
            val voiceMeta = when (voiceLanguage) {
                "fa" -> "فارسی"
                "en" -> "English"
                "ar" -> "العربية"
                else -> "Auto"
            }

            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubBentoCard(
                    iconRes = R.drawable.ic_ai_scan,
                    title = stringResource(R.string.ai_scan),
                    description = stringResource(R.string.ai_hub_scan_desc),
                    badgeText = stringResource(if (scanActive) R.string.ai_hub_status_on else R.string.ai_hub_status_off),
                    badgePositive = scanActive,
                    footerMeta = "$triggerMeta · $detectMeta",
                    selected = activeStudioTab == HubStudioTab.SCAN,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onBadgeClick = { toggleFloatingScan() },
                    onCardClick = {
                        activeStudioTab = if (activeStudioTab == HubStudioTab.SCAN) HubStudioTab.NONE else HubStudioTab.SCAN
                    }
                )

                HubBentoCard(
                    iconRes = R.drawable.ic_ai_mic,
                    title = stringResource(R.string.pref_whisper_voice_title),
                    description = stringResource(R.string.ai_hub_voice_desc),
                    badgeText = stringResource(if (whisperVoiceEnabled) R.string.ai_hub_status_on else R.string.ai_hub_status_off),
                    badgePositive = whisperVoiceEnabled,
                    footerMeta = "${stringResource(R.string.pref_voice_lang_title)}: $voiceMeta",
                    selected = activeStudioTab == HubStudioTab.VOICE,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onBadgeClick = {
                        whisperVoiceEnabled = !whisperVoiceEnabled
                        prefs.edit { putBoolean(AiSessionManager.PREF_WHISPER_VOICE, whisperVoiceEnabled) }
                    },
                    onCardClick = {
                        activeStudioTab = if (activeStudioTab == HubStudioTab.VOICE) HubStudioTab.NONE else HubStudioTab.VOICE
                    }
                )
            }

            AnimatedVisibility(visible = activeStudioTab == HubStudioTab.SCAN || activeStudioTab == HubStudioTab.VOICE) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = HubPalette.DrawerBg,
                    border = BorderStroke(1.dp, HubPalette.IndigoStart.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeStudioTab == HubStudioTab.SCAN) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.ai_scan_floating_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = HubPalette.TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_scan_floating_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HubPalette.TextMuted
                                    )
                                }
                                Switch(
                                    checked = scanActive,
                                    onCheckedChange = { toggleFloatingScan() },
                                    colors = hubSwitchColors
                                )
                            }

                            Button(
                                onClick = {
                                    ScreenScanCaptureCoordinator.launchDelayed(context, delayMs = 220L, fromKeyboard = false)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HubPalette.IndigoEnd,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.ai_scan_test_btn), fontWeight = FontWeight.SemiBold)
                            }

                            HorizontalDivider(color = HubPalette.Border)

                            Text(
                                text = stringResource(R.string.ai_scan_trigger_mode_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = HubPalette.TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = dockerTriggerMode == DockerTriggerMode.SECOND_LONG_PRESS,
                                    onClick = {
                                        dockerTriggerMode = DockerTriggerMode.SECOND_LONG_PRESS
                                        ScreenScanStore.setDockerTriggerMode(context, DockerTriggerMode.SECOND_LONG_PRESS)
                                        ScreenScanFloatingService.refreshBubbleAppearance()
                                    },
                                    colors = hubChipColors,
                                    border = BorderStroke(1.dp, if (dockerTriggerMode == DockerTriggerMode.SECOND_LONG_PRESS) HubPalette.IndigoStart else HubPalette.Border),
                                    label = { Text(stringResource(R.string.ai_scan_trigger_second_lp)) }
                                )
                                FilterChip(
                                    selected = dockerTriggerMode == DockerTriggerMode.SINGLE_TAP_WHEN_ARMED,
                                    onClick = {
                                        dockerTriggerMode = DockerTriggerMode.SINGLE_TAP_WHEN_ARMED
                                        ScreenScanStore.setDockerTriggerMode(context, DockerTriggerMode.SINGLE_TAP_WHEN_ARMED)
                                        ScreenScanFloatingService.refreshBubbleAppearance()
                                    },
                                    colors = hubChipColors,
                                    border = BorderStroke(1.dp, if (dockerTriggerMode == DockerTriggerMode.SINGLE_TAP_WHEN_ARMED) HubPalette.IndigoStart else HubPalette.Border),
                                    label = { Text(stringResource(R.string.ai_scan_trigger_single_tap)) }
                                )
                            }

                            Text(
                                text = stringResource(R.string.ai_scan_object_mode_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = HubPalette.TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = objectDetectionMode == ObjectDetectionMode.MLKIT_OFFLINE,
                                    onClick = {
                                        objectDetectionMode = ObjectDetectionMode.MLKIT_OFFLINE
                                        ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.MLKIT_OFFLINE)
                                    },
                                    colors = hubChipColors,
                                    border = BorderStroke(1.dp, if (objectDetectionMode == ObjectDetectionMode.MLKIT_OFFLINE) HubPalette.IndigoStart else HubPalette.Border),
                                    label = { Text(stringResource(R.string.ai_scan_object_mlkit)) }
                                )
                                FilterChip(
                                    selected = objectDetectionMode == ObjectDetectionMode.GEMINI_AI,
                                    onClick = {
                                        objectDetectionMode = ObjectDetectionMode.GEMINI_AI
                                        ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.GEMINI_AI)
                                    },
                                    colors = hubChipColors,
                                    border = BorderStroke(1.dp, if (objectDetectionMode == ObjectDetectionMode.GEMINI_AI) HubPalette.IndigoStart else HubPalette.Border),
                                    label = { Text(stringResource(R.string.ai_scan_object_gemini)) }
                                )
                                FilterChip(
                                    selected = objectDetectionMode == ObjectDetectionMode.MANUAL,
                                    onClick = {
                                        objectDetectionMode = ObjectDetectionMode.MANUAL
                                        ScreenScanStore.setObjectDetectionMode(context, ObjectDetectionMode.MANUAL)
                                    },
                                    colors = hubChipColors,
                                    border = BorderStroke(1.dp, if (objectDetectionMode == ObjectDetectionMode.MANUAL) HubPalette.IndigoStart else HubPalette.Border),
                                    label = { Text(stringResource(R.string.ai_scan_object_manual)) }
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    val assistIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    val launched = runCatching { context.startActivity(assistIntent) }.isSuccess
                                    if (!launched) {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }
                                    }
                                },
                                border = BorderStroke(1.dp, HubPalette.Border),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = HubPalette.TextPrimary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(R.string.ai_scan_set_assistant_btn))
                            }

                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    },
                                    border = BorderStroke(1.dp, HubPalette.Border),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (accessibilityScanReady) HubPalette.MintBadge else HubPalette.TextPrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        stringResource(
                                            if (accessibilityScanReady) R.string.ai_scan_accessibility_active_btn
                                            else R.string.ai_scan_accessibility_enable_btn
                                        )
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.ai_scan_tips_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = HubPalette.TextMuted
                            )
                        } else if (activeStudioTab == HubStudioTab.VOICE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.pref_whisper_voice_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = HubPalette.TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.pref_whisper_voice_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HubPalette.TextMuted
                                    )
                                }
                                Switch(
                                    checked = whisperVoiceEnabled,
                                    onCheckedChange = {
                                        whisperVoiceEnabled = it
                                        prefs.edit { putBoolean(AiSessionManager.PREF_WHISPER_VOICE, it) }
                                    },
                                    colors = hubSwitchColors
                                )
                            }

                            Text(
                                text = stringResource(R.string.pref_voice_lang_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = HubPalette.TextPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("auto" to "Auto", "fa" to "فارسی", "en" to "English", "ar" to "العربية").forEach { (code, name) ->
                                    val selected = voiceLanguage == code
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            voiceLanguage = code
                                            prefs.edit { putString(AiSessionManager.PREF_VOICE_LANGUAGE, code) }
                                        },
                                        colors = hubChipColors,
                                        border = BorderStroke(1.dp, if (selected) HubPalette.IndigoStart else HubPalette.Border),
                                        label = { Text(name) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 2x2 Studio Bento Grid - Row 2 (Offline Translator + Smart Snippets)
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubBentoCard(
                    iconRes = R.drawable.ic_ai_translate,
                    title = stringResource(R.string.ai_offline_plugin_title),
                    description = stringResource(R.string.ai_hub_translator_desc),
                    badgeText = if (pluginInstalled) "${stringResource(R.string.ai_hub_status_ready)} ✓"
                    else stringResource(R.string.ai_hub_status_setup),
                    badgePositive = pluginInstalled,
                    footerMeta = if (translateFallback) "AI Fallback ✓" else "Offline-First",
                    selected = activeStudioTab == HubStudioTab.TRANSLATOR,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onBadgeClick = {
                        if (pluginInstalled) {
                            context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)?.let { launch ->
                                runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            }
                        } else {
                            activeStudioTab = HubStudioTab.TRANSLATOR
                        }
                    },
                    onCardClick = {
                        activeStudioTab = if (activeStudioTab == HubStudioTab.TRANSLATOR) HubStudioTab.NONE else HubStudioTab.TRANSLATOR
                    }
                )

                HubBentoCard(
                    iconRes = R.drawable.ic_snippets,
                    title = stringResource(R.string.pref_snippets_title),
                    description = stringResource(R.string.ai_hub_snippets_desc),
                    badgeText = stringResource(R.string.ai_hub_snippets_active, snippetsList.size),
                    badgePositive = true,
                    badgeAsPlainText = true,
                    footerMeta = stringResource(
                        if (snippetsAutoExpand) R.string.ai_hub_status_on else R.string.ai_hub_status_off
                    ) + " · " + stringResource(R.string.pref_snippets_auto_expand),
                    selected = activeStudioTab == HubStudioTab.SNIPPETS,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onBadgeClick = {
                        activeStudioTab = if (activeStudioTab == HubStudioTab.SNIPPETS) HubStudioTab.NONE else HubStudioTab.SNIPPETS
                    },
                    onCardClick = {
                        activeStudioTab = if (activeStudioTab == HubStudioTab.SNIPPETS) HubStudioTab.NONE else HubStudioTab.SNIPPETS
                    }
                )
            }

            AnimatedVisibility(visible = activeStudioTab == HubStudioTab.TRANSLATOR || activeStudioTab == HubStudioTab.SNIPPETS) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = HubPalette.DrawerBg,
                    border = BorderStroke(1.dp, HubPalette.IndigoStart.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (activeStudioTab == HubStudioTab.TRANSLATOR) {
                            Text(
                                text = stringResource(
                                    if (pluginInstalled) R.string.ai_offline_plugin_active
                                    else R.string.ai_offline_plugin_missing
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (pluginInstalled) HubPalette.MintBadge else HubPalette.TextMuted
                            )
                            HorizontalDivider(color = HubPalette.Border)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.ai_translate_fallback_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = HubPalette.TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.ai_translate_fallback_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HubPalette.TextMuted
                                    )
                                }
                                Switch(
                                    checked = translateFallback,
                                    onCheckedChange = {
                                        translateFallback = it
                                        prefs.edit { putBoolean(AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, it) }
                                    },
                                    colors = hubSwitchColors
                                )
                            }
                            if (pluginInstalled) {
                                OutlinedButton(
                                    onClick = {
                                        context.packageManager.getLaunchIntentForPackage(PLUGIN_PACKAGE)?.let { launch ->
                                            runCatching { context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                        }
                                    },
                                    border = BorderStroke(1.dp, HubPalette.Border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HubPalette.TextPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${stringResource(R.string.ai_hub_open_translator)} ↗")
                                }
                            }
                        } else if (activeStudioTab == HubStudioTab.SNIPPETS) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.pref_snippets_auto_expand),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = HubPalette.TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.snippet_placeholders_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFA7ADFF)
                                    )
                                }
                                Switch(
                                    checked = snippetsAutoExpand,
                                    onCheckedChange = {
                                        snippetsAutoExpand = it
                                        prefs.edit { putBoolean(SnippetManager.PREF_AUTO_EXPAND_SNIPPETS, it) }
                                    },
                                    colors = hubSwitchColors
                                )
                            }
                            HorizontalDivider(color = HubPalette.Border)
                            snippetsList.forEach { s ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "${s.label} (${s.shortcut})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = HubPalette.TextPrimary
                                        )
                                        Text(
                                            s.expansion,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = HubPalette.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(onClick = {
                                        snippetManager.deleteSnippet(s.id)
                                        snippetsList = snippetManager.getAllSnippets()
                                    }) {
                                        Text(stringResource(R.string.snippet_delete), color = HubPalette.ErrorText)
                                    }
                                }
                            }
                            if (showAddSnippet) {
                                HorizontalDivider(color = HubPalette.Border)
                                OutlinedTextField(
                                    value = newSnippetShortcut,
                                    onValueChange = { newSnippetShortcut = it },
                                    label = { Text(stringResource(R.string.snippet_shortcut_hint)) },
                                    singleLine = true,
                                    colors = hubFieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newSnippetExpansion,
                                    onValueChange = { newSnippetExpansion = it },
                                    label = { Text(stringResource(R.string.snippet_expansion_hint)) },
                                    colors = hubFieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = newSnippetLabel,
                                    onValueChange = { newSnippetLabel = it },
                                    label = { Text(stringResource(R.string.snippet_label_hint)) },
                                    singleLine = true,
                                    colors = hubFieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            if (newSnippetShortcut.isNotBlank() && newSnippetExpansion.isNotBlank()) {
                                                snippetManager.addSnippet(newSnippetShortcut, newSnippetExpansion, newSnippetLabel)
                                                snippetsList = snippetManager.getAllSnippets()
                                                newSnippetShortcut = ""; newSnippetExpansion = ""; newSnippetLabel = ""
                                                showAddSnippet = false
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = HubPalette.IndigoEnd, contentColor = Color.White)
                                    ) {
                                        Text(stringResource(R.string.ai_add))
                                    }
                                    TextButton(onClick = { showAddSnippet = false }) {
                                        Text(stringResource(android.R.string.cancel), color = HubPalette.TextMuted)
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { showAddSnippet = true },
                                    border = BorderStroke(1.dp, HubPalette.Border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HubPalette.TextPrimary)
                                ) {
                                    Text(stringResource(R.string.snippet_add))
                                }
                            }
                        }
                    }
                }
            }

            // 4. Bottom Full-Width AI Engine Card (matches MHRBoard Hub mockup)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = HubPalette.CardBg,
                border = BorderStroke(1.dp, HubPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ai_hub_engine_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HubPalette.TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.ai_hub_engine_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = HubPalette.TextMuted
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (apiKey.isNotBlank()) HubPalette.EmeraldChipBg else HubPalette.IconWell,
                            border = BorderStroke(
                                1.dp,
                                if (apiKey.isNotBlank()) HubPalette.EmeraldChipBorder else HubPalette.Border
                            )
                        ) {
                            Text(
                                text = stringResource(
                                    if (apiKey.isNotBlank()) R.string.ai_hub_configured
                                    else R.string.ai_hub_key_needed
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (apiKey.isNotBlank()) HubPalette.MintBadge else HubPalette.TextMuted,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiProviderType.entries.forEach { provider ->
                                val selected = activeProvider == provider
                                val pLabel = when (provider) {
                                    AiProviderType.GEMINI -> "Gemini"
                                    AiProviderType.GROQ -> "Groq"
                                    AiProviderType.CUSTOM_OPENAI -> "Local"
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (selected) HubPalette.EmeraldChipBg else HubPalette.SlateChipBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) HubPalette.EmeraldChipBorder else HubPalette.Border
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable {
                                                activeProvider = provider
                                                val cfg = keyStore.getConfig(provider)
                                                apiKey = cfg.apiKey; baseUrl = cfg.baseUrl; model = cfg.model
                                                statusMessage = null; statusIsError = false
                                                if (cfg.apiKey.isBlank()) expandCredentials = true
                                            }
                                    ) {
                                        Text(
                                            text = pLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) HubPalette.MintBadge else HubPalette.TextPrimary,
                                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp)
                                        )
                                    }
                                    if (selected) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = stringResource(R.string.ai_hub_selected),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = HubPalette.MintBadge
                                        )
                                    }
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = HubPalette.EmeraldChipBg,
                                border = BorderStroke(1.dp, HubPalette.EmeraldChipBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable(enabled = !isTesting) { testAiConnection() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isTesting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = HubPalette.MintBadge
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.ai_test),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = HubPalette.MintBadge
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.ai_hub_test_connection),
                                style = MaterialTheme.typography.labelSmall,
                                color = HubPalette.TextMuted
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = HubPalette.IconWell.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, HubPalette.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expandCredentials = !expandCredentials }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${stringResource(R.string.ai_hub_edit_credentials)} · ${model.ifBlank { activeProvider.defaultModel }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = HubPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (expandCredentials) "▲" else "▼",
                                style = MaterialTheme.typography.labelSmall,
                                color = HubPalette.TextMuted
                            )
                        }
                    }

                    AnimatedVisibility(visible = expandCredentials) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = { Text(stringResource(R.string.ai_api_key_label)) },
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    TextButton(onClick = { showApiKey = !showApiKey }) {
                                        Text(
                                            text = stringResource(if (showApiKey) R.string.ai_hide else R.string.ai_show),
                                            color = Color(0xFFA7ADFF)
                                        )
                                    }
                                },
                                singleLine = true,
                                colors = hubFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = model,
                                onValueChange = { model = it },
                                label = { Text(stringResource(R.string.ai_model_label)) },
                                singleLine = true,
                                colors = hubFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text(stringResource(R.string.ai_base_url_label)) },
                                singleLine = true,
                                colors = hubFieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        keyStore.saveConfig(activeProvider, apiKey, baseUrl, model)
                                        savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
                                        statusIsError = false
                                        statusMessage = context.getString(R.string.ai_saved_status, activeProvider.name)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = HubPalette.IndigoEnd, contentColor = Color.White),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.ai_save))
                                }

                                OutlinedButton(
                                    enabled = !isTesting,
                                    onClick = { testAiConnection() },
                                    border = BorderStroke(1.dp, HubPalette.Border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HubPalette.TextPrimary),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.ai_test))
                                }

                                TextButton(onClick = {
                                    keyStore.saveConfig(activeProvider, "", activeProvider.defaultBaseUrl, activeProvider.defaultModel)
                                    apiKey = ""; baseUrl = activeProvider.defaultBaseUrl; model = activeProvider.defaultModel
                                    savedHasAnyKey = AiProviderType.entries.any { keyStore.getConfig(it).apiKey.isNotBlank() }
                                    statusIsError = false
                                    statusMessage = context.getString(R.string.ai_cleared_status, activeProvider.name)
                                }) {
                                    Text(stringResource(R.string.ai_clear), color = HubPalette.TextMuted)
                                }
                            }
                        }
                    }

                    statusMessage?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (statusIsError) HubPalette.ErrorBg else HubPalette.EmeraldChipBg,
                            border = BorderStroke(
                                1.dp,
                                if (statusIsError) HubPalette.ErrorText.copy(alpha = 0.45f) else HubPalette.EmeraldChipBorder
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusIsError) HubPalette.ErrorText else HubPalette.MintBadge,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HubStepPill(
    title: String,
    subtitle: String,
    done: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgModifier = if (done) {
        Modifier.background(Brush.horizontalGradient(listOf(HubPalette.IndigoStart, HubPalette.IndigoEnd)))
    } else {
        Modifier.background(HubPalette.PendingStep)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .then(bgModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (done) Color.White else HubPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (done) Color.White.copy(alpha = 0.88f) else HubPalette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = if (done) HubPalette.MintBadge else HubPalette.IconWell,
                modifier = Modifier.size(18.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (done) {
                        Icon(
                            painter = painterResource(R.drawable.ic_setup_check),
                            contentDescription = null,
                            tint = HubPalette.MintDarkText,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(HubPalette.TextMuted)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubBentoCard(
    iconRes: Int,
    title: String,
    description: String,
    badgeText: String,
    badgePositive: Boolean,
    footerMeta: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    badgeAsPlainText: Boolean = false,
    onBadgeClick: () -> Unit,
    onCardClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = HubPalette.CardBg,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) HubPalette.BorderActive else HubPalette.Border
        ),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onCardClick)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = HubPalette.IconWell,
                        border = BorderStroke(1.dp, HubPalette.Border),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                tint = if (selected) Color(0xFFA7ADFF) else HubPalette.TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    if (badgeAsPlainText) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = HubPalette.MintBadge,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onBadgeClick)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (badgePositive) HubPalette.MintBadge else HubPalette.IconWell,
                            border = if (badgePositive) null else BorderStroke(1.dp, HubPalette.Border),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onBadgeClick)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (badgePositive) HubPalette.MintDarkText else HubPalette.TextMuted,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HubPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = HubPalette.TextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = footerMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color(0xFFA7ADFF) else HubPalette.TextMuted.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (selected) "▲" else "▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color(0xFFA7ADFF) else HubPalette.TextMuted
                )
            }
        }
    }
}

fun createAiSettings(context: Context) = listOf(
    Setting(context, AiSessionManager.PREF_AI_TRANSLATE_FALLBACK, R.string.ai_translate_fallback_title, R.string.ai_translate_fallback_summary) { SwitchPreference(it, false) }
)

package com.encatch.androidtester

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.encatch.android.EncatchInlineFormView
import com.encatch.core.Encatch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import com.encatch.core.UserTraits

/** What the SDK says about the identity (`Encatch.isIdentified()`), shown on Login and Home. */
@Composable
private fun IdentifiedLine(identified: Boolean) {
    Text(
        "Encatch.isIdentified(): ${if (identified) "yes" else "no"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Centered hero used on Setup/Login/EditProfile: brand mark, bold title, secondary caption. */
@Composable
private fun HeroHeader(title: String, caption: String, avatar: (@Composable () -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
    ) {
        if (avatar != null) avatar() else BrandMark()
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
    }
}

@Composable
fun SetupScreen(
    initialEnvironment: TesterEnvironment,
    initialOptions: SdkOptions,
    onContinue: (environment: TesterEnvironment, apiKey: String, formId: String, interceptorFormId: String, options: SdkOptions) -> Unit,
) {
    var environment by remember { mutableStateOf(initialEnvironment) }
    // Prefilled (still editable) from the developer-local dev-tester-defaults.properties
    // baked in at build time — empty strings when the git-ignored file is absent.
    var apiKey by remember { mutableStateOf(BuildConfig.DEV_DEFAULT_API_KEY) }
    var formId by remember { mutableStateOf(BuildConfig.DEV_DEFAULT_FORM_ID) }
    var interceptorFormId by remember { mutableStateOf("") }
    var persistUser by remember { mutableStateOf(initialOptions.persistUser) }
    var autoStartVisitor by remember { mutableStateOf(initialOptions.autoStartVisitorSession) }
    var automaticScreens by remember { mutableStateOf(initialOptions.automaticScreens) }
    var trackActivities by remember { mutableStateOf(initialOptions.trackActivities) }

    Column(
        Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HeroHeader(
            title = "Encatch Tester",
            caption = "Enter your API key and default form id. Saved locally on this device — the same build works for any tester or environment.",
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Environment")
            TesterCard {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    TesterEnvironment.entries.forEachIndexed { index, env ->
                        SegmentedButton(
                            selected = environment == env,
                            onClick = { environment = env },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = TesterEnvironment.entries.size),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.primary,
                                activeContentColor = MaterialTheme.colorScheme.background,
                                inactiveContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                inactiveContentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                            icon = {},
                        ) { Text(env.label, fontWeight = FontWeight.SemiBold) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "${environment.apiBaseUrl} · ${environment.webHost}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Credentials")
            TesterCard {
                FieldLabel("API key", required = true)
                Spacer(Modifier.height(6.dp))
                FilledField(apiKey, { apiKey = it }, placeholder = "en_dev_…")
                Spacer(Modifier.height(14.dp))
                FieldLabel("Default form id (feedback config)", required = true)
                Spacer(Modifier.height(6.dp))
                FilledField(formId, { formId = it }, placeholder = "form id")
                Spacer(Modifier.height(14.dp))
                FieldLabel("Interceptor test form id (optional)")
                Spacer(Modifier.height(6.dp))
                FilledField(interceptorFormId, { interceptorFormId = it }, placeholder = "form id")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("SDK options")
            TesterCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.toggleable(value = persistUser, role = Role.Switch, onValueChange = { persistUser = it }),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Keep the user after an app restart", fontWeight = FontWeight.SemiBold)
                        Text(
                            "EncatchConfig.persistUserAcrossRestarts. Off: the user lives in memory for this app run only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = persistUser, onCheckedChange = null)
                }
            }
            OptionSwitch(
                title = "Start the session for visitors",
                detail = "EncatchConfig.autoStartVisitorSession. Off: no ping and no automatic screens for a visitor until sign-in or startSession().",
                checked = autoStartVisitor,
                onChange = { autoStartVisitor = it },
            )
            OptionSwitch(
                title = "Automatic screens",
                detail = "The tester's screens go out through Encatch.trackScreenAutomatically (session rules apply) instead of trackScreen.",
                checked = automaticScreens,
                onChange = { automaticScreens = it },
            )
            OptionSwitch(
                title = "Track activities",
                detail = "EncatchConfig.autoTrackScreens: the activity in focus is a screen (here always MainActivity).",
                checked = trackActivities,
                onChange = { trackActivities = it },
            )
        }

        PrimaryPillButton(
            text = "Save & continue",
            onClick = {
                val options = SdkOptions(persistUser, autoStartVisitor, automaticScreens, trackActivities)
                onContinue(environment, apiKey.trim(), formId.trim(), interceptorFormId.trim(), options)
            },
            enabled = apiKey.isNotBlank() && formId.isNotBlank(),
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun LoginScreen(
    savedUsers: List<TestUser>,
    onSelectUser: (TestUser) -> Unit,
    onSaveNewUser: (TestUser) -> Unit,
    onEditProfile: (String) -> Unit,
    selectedUsername: String?,
    identified: Boolean,
    onIdentify: () -> Unit,
    onChangeSetup: () -> Unit,
) {
    var showNewUserForm by remember { mutableStateOf(false) }
    var newUsername by remember { mutableStateOf("") }
    var newEmail by remember { mutableStateOf("") }
    var newDisplayName by remember { mutableStateOf("") }

    Column(
        Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HeroHeader(
            title = "Log in",
            caption = "Mock login — calls Encatch.identifyUser(username). Saved users are local to this tester, independent of the SDK.",
        )
        IdentifiedLine(identified)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Saved users")
            TesterCard {
                if (savedUsers.isEmpty()) {
                    Text(
                        "No saved users yet — add one below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
                savedUsers.forEach { user ->
                    val selected = selectedUsername == user.username
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.inkSoft
                                else MaterialTheme.colorScheme.secondaryContainer,
                            )
                            .clickable { onSelectUser(user) }
                            .padding(10.dp),
                    ) {
                        InitialsAvatar(name = user.displayName.ifBlank { user.username })
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(user.username, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            if (user.displayName.isNotBlank() || user.email.isNotBlank()) {
                                Text(
                                    listOf(user.displayName, user.email).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        Icon(
                            if (selected) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.ink
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                if (!showNewUserForm) {
                    QuietTextButton("+ New user", onClick = { showNewUserForm = true }, color = MaterialTheme.colorScheme.ink)
                } else {
                    FilledField(newUsername, { newUsername = it }, placeholder = "Username")
                    Spacer(Modifier.height(10.dp))
                    FilledField(newEmail, { newEmail = it }, placeholder = "Email")
                    Spacer(Modifier.height(10.dp))
                    FilledField(newDisplayName, { newDisplayName = it }, placeholder = "Display name")
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryPillButton(
                            text = "Save user",
                            onClick = {
                                onSaveNewUser(TestUser(newUsername.trim(), newEmail.trim(), newDisplayName.trim()))
                                showNewUserForm = false
                                newUsername = ""; newEmail = ""; newDisplayName = ""
                            },
                            enabled = newUsername.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            fillWidth = false,
                        )
                        QuietTextButton("Cancel", onClick = { showNewUserForm = false }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (selectedUsername != null) {
                SecondaryPillButton("Edit profile before sign in", onClick = { onEditProfile(selectedUsername) })
            }
            PrimaryPillButton("Identify user", onClick = onIdentify, enabled = selectedUsername != null)
            QuietTextButton("Change API key & setup", onClick = onChangeSetup)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun EditProfileScreen(
    username: String,
    initialEmail: String,
    initialDisplayName: String,
    onSave: (email: String, displayName: String) -> Unit,
    onBack: () -> Unit,
) {
    var email by remember { mutableStateOf(initialEmail) }
    var displayName by remember { mutableStateOf(initialDisplayName) }

    Column(
        Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        HeroHeader(
            title = "Edit profile",
            caption = "@$username",
            avatar = { InitialsAvatar(name = displayName.ifBlank { username }, size = 64.dp) },
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Profile traits")
            TesterCard {
                FieldLabel("Email")
                Spacer(Modifier.height(6.dp))
                FilledField(email, { email = it }, placeholder = "name@example.com")
                Spacer(Modifier.height(14.dp))
                FieldLabel("Display name")
                Spacer(Modifier.height(6.dp))
                FilledField(displayName, { displayName = it }, placeholder = "Display name")
            }
        }

        PrimaryPillButton("Save & identify", onClick = { onSave(email.trim(), displayName.trim()) })
        QuietTextButton("Back", onClick = onBack)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun HomeScreen(
    userName: String?,
    identified: Boolean,
    lastEvent: String,
    interceptorFormId: String?,
    onShowModalForm: () -> Unit,
    onShowPrefilledForm: () -> Unit,
    onShowInterceptorForm: (String) -> Unit,
    onEditProfile: () -> Unit,
) {
    LaunchedEffect(Unit) {
        trackTesterScreen("Home")
        Encatch.trackEvent("home_viewed")
    }

    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        IdentifiedLine(identified)
        if (!userName.isNullOrBlank()) {
            TesterCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialsAvatar(name = userName, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Signed in as",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(userName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Edit profile",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.ink,
                        modifier = Modifier.clickable(onClick = onEditProfile).padding(4.dp),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Last SDK event")
            TesterCard {
                Text(
                    lastEvent,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Forms")
            TesterCard {
                PrimaryPillButton("Show Form", onClick = onShowModalForm)
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton("Prefill answers & show form…", onClick = onShowPrefilledForm)
                if (!interceptorFormId.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    SecondaryPillButton("Show Form (interceptor test)", onClick = { onShowInterceptorForm(interceptorFormId) })
                }
            }
        }

        // identifyUser dedupe and setUserProperties (RN SDK 1.5.0 flow E14)
        if (!userName.isNullOrBlank()) {
            val scope = rememberCoroutineScope()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader("User properties")
                TesterCard {
                    SecondaryPillButton("Identify again", onClick = { scope.launch { Encatch.identifyUser(userName) } })
                    Spacer(Modifier.height(10.dp))
                    // E8 (Mock environment): a secure identify whose signature is already expired (the
                    // mock-server signs it 20 min old)
                    if (MockSignature.baseUrl != null) SecondaryPillButton(
                        "Sign in: expired signature",
                        onClick = {
                            scope.launch {
                                MockSignature.sign(userName, ageMinutes = 20)?.let {
                                    Encatch.identifyUser(userName, options = com.encatch.core.IdentifyOptions(secure = it))
                                }
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryPillButton(
                        "Identify: plan free",
                        onClick = {
                            scope.launch {
                                Encatch.identifyUser(userName, UserTraits(set = mapOf("e2e_plan" to JsonPrimitive("free"))))
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    SecondaryPillButton(
                        "Set properties",
                        onClick = {
                            scope.launch {
                                Encatch.setUserProperties(
                                    userName,
                                    UserTraits(set = mapOf("e2e_plan" to JsonPrimitive("team")), increment = mapOf("e2e_count" to 1.0)),
                                )
                            }
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private val TRACK_EVENT_PRESETS = listOf("button_clicked", "feature_used", "purchase_started", "survey_viewed", "home_viewed")
private val TRACK_SCREEN_PRESETS = listOf("/home", "/dashboard", "/settings", "/dashboard/encatch-test")

/** Wrapping chip row for the preset buttons, plus a custom-value field with an inline action. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetCard(
    presets: List<String>,
    fieldLabel: String,
    fieldPlaceholder: String,
    fieldValue: String,
    onFieldChange: (String) -> Unit,
    actionLabel: String,
    onPreset: (String) -> Unit,
    onAction: () -> Unit,
) {
    TesterCard {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            presets.forEach { preset -> ChipButton(preset) { onPreset(preset) } }
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(12.dp))
        FieldLabel(fieldLabel)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledField(fieldValue, onFieldChange, placeholder = fieldPlaceholder, modifier = Modifier.weight(1f))
            SecondaryPillButton(
                text = actionLabel,
                onClick = onAction,
                enabled = fieldValue.isNotBlank(),
                fillWidth = false,
            )
        }
    }
}

@Composable
fun EventsScreen(onTrackEvent: (String) -> Unit, onTrackScreen: (String) -> Unit) {
    LaunchedEffect(Unit) { trackTesterScreen("Events") }
    var customEvent by remember { mutableStateOf("test_event") }
    var customScreen by remember { mutableStateOf("/dashboard/encatch-test") }

    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("trackEvent presets")
            PresetCard(
                presets = TRACK_EVENT_PRESETS,
                fieldLabel = "Custom event",
                fieldPlaceholder = "event_name",
                fieldValue = customEvent,
                onFieldChange = { customEvent = it },
                actionLabel = "Fire",
                onPreset = onTrackEvent,
                onAction = { onTrackEvent(customEvent.trim()) },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("trackScreen presets")
            PresetCard(
                presets = TRACK_SCREEN_PRESETS,
                fieldLabel = "Custom screen",
                fieldPlaceholder = "/path",
                fieldValue = customScreen,
                onFieldChange = { customScreen = it },
                actionLabel = "Track",
                onPreset = onTrackScreen,
                onAction = { onTrackScreen(customScreen.trim()) },
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Flat info banner card: ink info glyph + secondary caption. */
@Composable
private fun InfoCard(text: String) {
    TesterCard {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.ink,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Rounded flat-gray container around the SDK's inline slot view. */
@Composable
private fun InlineSlot(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TesterTheme.CornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        content()
    }
}

@Composable
fun InlineExactScreen(exactFormId: String, onShowExact: () -> Unit) {
    LaunchedEffect(Unit) { trackTesterScreen("InlineExact") }
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        InfoCard("Claims \"$exactFormId\" — only renders inline when that exact form id is shown.")
        PrimaryPillButton("Show Exact Form (renders inline below)", onClick = onShowExact)
        // Only one tab's screen is composed at a time in this app (a plain when-based nav, not an
        // IndexedStack), so there's no risk of an offstage tab's inline slot stealing registration —
        // unlike Flutter's tester, no enabled-gating is needed here.
        InlineSlot {
            AndroidView(
                factory = { context -> EncatchInlineFormView(context).apply { formId = exactFormId } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun InlineAnyScreen(onShowWildcard: (String) -> Unit, onTriggerFallback: () -> Unit) {
    LaunchedEffect(Unit) { trackTesterScreen("InlineAny") }
    var wildcardFormId by remember { mutableStateOf("") }

    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        InfoCard("Catches any form id not exactly claimed elsewhere.")
        TesterCard {
            FieldLabel("Form id")
            Spacer(Modifier.height(6.dp))
            FilledField(wildcardFormId, { wildcardFormId = it }, placeholder = "form id")
            Spacer(Modifier.height(12.dp))
            PrimaryPillButton(
                "Show Form (renders inline below)",
                onClick = { onShowWildcard(wildcardFormId.trim()) },
                enabled = wildcardFormId.isNotBlank(),
            )
            QuietTextButton(
                "Trigger unmatched form → modal fallback",
                onClick = onTriggerFallback,
                color = MaterialTheme.colorScheme.ink,
            )
        }
        InlineSlot {
            AndroidView(
                factory = { context -> EncatchInlineFormView(context).apply { formId = null } },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Modal prompting for a locale/country code to switch the SDK to. Apply is disabled while the
 * input is blank; the applied value is echoed back in the Localization card so the click has
 * visible feedback (the SDK setters themselves are silent — they only affect the NEXT showForm).
 */
@Composable
private fun LocaleInputDialog(
    title: String,
    placeholder: String,
    initial: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                FilledField(input, { input = it }, placeholder = placeholder)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Applies to the next form shown — an already-open form keeps its language.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(input.trim()); onDismiss() },
                enabled = input.isNotBlank(),
            ) { Text("Apply", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun SettingsScreen(
    prefs: TesterPrefs,
    appliedLocale: String?,
    appliedCountry: String?,
    onSetLocale: (String) -> Unit,
    onSetCountry: (String) -> Unit,
    onChangeSetup: () -> Unit,
) {
    LaunchedEffect(Unit) { trackTesterScreen("Settings") }
    var showLocaleDialog by remember { mutableStateOf(false) }
    var showCountryDialog by remember { mutableStateOf(false) }

    if (showLocaleDialog) {
        LocaleInputDialog(
            title = "Set Locale",
            placeholder = "e.g. fr-FR, hi-IN",
            initial = appliedLocale ?: "",
            onApply = onSetLocale,
            onDismiss = { showLocaleDialog = false },
        )
    }
    if (showCountryDialog) {
        LocaleInputDialog(
            title = "Set Country",
            placeholder = "e.g. FR, IN",
            initial = appliedCountry ?: "",
            onApply = onSetCountry,
            onDismiss = { showCountryDialog = false },
        )
    }

    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 16.dp).verticalScroll(rememberScrollState()).imePadding(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Current configuration")
            TesterCard {
                InfoRow("SDK variant", "Android native (com.encatch:android)")
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("Environment", prefs.environment.label)
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("Form id", prefs.formId ?: "—")
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("API base URL", prefs.apiBaseUrl ?: "(default)")
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("Web host", prefs.webHost ?: "(default)")
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("Interceptor form id", prefs.interceptorFormId ?: "(none)")
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader("Localization")
            TesterCard {
                InfoRow("Locale", appliedLocale ?: "(device default)")
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outline)
                InfoRow("Country", appliedCountry ?: "(unset)")
                Spacer(Modifier.height(12.dp))
                SecondaryPillButton("Set Locale…", onClick = { showLocaleDialog = true })
                Spacer(Modifier.height(10.dp))
                SecondaryPillButton("Set Country…", onClick = { showCountryDialog = true })
            }
        }

        QuietTextButton("Change API key & setup", onClick = onChangeSetup, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(4.dp))
    }
}

/** Full-screen terminal route (Billing / RouteNotFound): centered glyph, bold title, caption. */
@Composable
private fun TerminalRouteScreen(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    caption: String,
    buttonLabel: String,
    onButton: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            caption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        PrimaryPillButton(buttonLabel, onClick = onButton)
    }
}

@Composable
fun BillingScreen(route: String, onBackToHome: () -> Unit) {
    LaunchedEffect(Unit) { trackTesterScreen("Billing") }
    TerminalRouteScreen(
        icon = Icons.Filled.ShoppingCart,
        iconTint = MaterialTheme.colorScheme.ink,
        title = "Billing",
        caption = "Reached via CTA app_navigate route: \"$route\"",
        buttonLabel = "Back to home",
        onButton = onBackToHome,
    )
}

@Composable
fun RouteNotFoundScreen(route: String, onGoBack: () -> Unit) {
    LaunchedEffect(Unit) { trackTesterScreen("RouteNotFound") }
    TerminalRouteScreen(
        icon = Icons.Filled.Info,
        iconTint = Color(0xFFE8A33D),
        title = "Route not found",
        caption = "The CTA requested an unmapped route: \"$route\"",
        buttonLabel = "Go back",
        onButton = onGoBack,
    )
}

/**
 * Tracks one of the tester's screens the way Setup asked: as an automatic screen
 * (`Encatch.trackScreenAutomatically`, the session rules apply) or with `Encatch.trackScreen`.
 */
object TesterScreenMode {
    @Volatile var automatic: Boolean = false
}

suspend fun trackTesterScreen(name: String) {
    if (TesterScreenMode.automatic) Encatch.trackScreenAutomatically(name) else Encatch.trackScreen(name)
}

/** Setup's SDK options. */
data class SdkOptions(
    val persistUser: Boolean,
    val autoStartVisitorSession: Boolean,
    val automaticScreens: Boolean,
    val trackActivities: Boolean,
)

@Composable
private fun OptionSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    TesterCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

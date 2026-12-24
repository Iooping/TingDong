package com.josh.translator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * TingDong account screens (v0.7): an account is required in the
 * public build (the guest path was removed so every user is a known
 * customer) — Google sign-in or email/password. Sign-in needs
 * internet once; the session then persists offline and translation
 * itself never needs the network. The owner build bypasses this
 * screen entirely.
 */
@Composable
internal fun TingDongMark(size: Int = 72) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(Blue, CircleShape)
            .semantics { contentDescription = "TingDong logo" },
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy((size / 12).dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(width = (size / 10).dp, height = (size / 3).dp)
                    .background(Color(0xFFFFF8F0), RoundedCornerShape(50))
            )
            Box(
                Modifier
                    .size(width = (size / 10).dp, height = (size / 2).dp)
                    .background(Amber, RoundedCornerShape(50))
            )
            Box(
                Modifier
                    .size(width = (size / 10).dp, height = (size / 3).dp)
                    .background(Color(0xFFFFF8F0), RoundedCornerShape(50))
            )
        }
    }
}

@Composable
internal fun AuthScreen(
    onSignedIn: (AuthSession) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var retryTick by remember { mutableStateOf(0) }
    val config = remember(retryTick) { FirebaseConfig.load(context) }
    val configured = config.isConfigured

    var signUpMode by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun submit() {
        error = null
        notice = null
        if (signUpMode) {
            AuthValidation.nameError(name)?.let { error = it; return }
        }
        AuthValidation.emailError(email)?.let { error = it; return }
        AuthValidation.passwordError(password)?.let { error = it; return }
        if (signUpMode && !consent) {
            error = "Please agree to the privacy note to create your account."
            return
        }
        busy = true
        scope.launch {
            try {
                val session = if (signUpMode) {
                    FirebaseAuthClient.signUp(context, name, email, password)
                } else {
                    FirebaseAuthClient.signIn(context, email, password)
                }
                onSignedIn(session)
            } catch (e: AuthException) {
                error = e.message
            } catch (e: Exception) {
                error = "No connection. Sign-in needs internet once — " +
                    "after that TingDong works fully offline."
            } finally {
                busy = false
            }
        }
    }

    fun submitGoogle() {
        error = null
        notice = null
        if (!config.isGoogleConfigured) {
            error = "Google sign-in isn't switched on yet — " +
                "please use email for now."
            return
        }
        if (!consent) {
            error = "Please agree to the privacy note to continue " +
                "with Google."
            return
        }
        busy = true
        scope.launch {
            try {
                val profile = GoogleSignIn.requestIdToken(
                    context, config.googleWebClientId
                )
                val session = FirebaseAuthClient.signInWithGoogleIdToken(
                    context, profile.idToken, profile.name, profile.email
                )
                onSignedIn(session)
            } catch (e: AuthException) {
                error = e.message
            } catch (e: Exception) {
                error = "Google sign-in didn't work. Check your " +
                    "connection, or use email instead."
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        TingDongMark()
        Text(
            "TingDong 聽懂",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Ink
        )
        Text(
            "Understand by listening",
            fontSize = 14.sp,
            color = Muted,
            textAlign = TextAlign.Center
        )
        Text(
            "Create your free account once — then translate, speak, " +
                "and listen fully offline, even in airplane mode.",
            fontSize = 13.sp,
            color = Muted,
            textAlign = TextAlign.Center
        )

        if (!configured) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = WarmCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Accounts aren't switched on in this build yet, " +
                        "so TingDong can't sign you in. Please update " +
                        "the app or try again — translation will work " +
                        "fully offline once you're signed in.",
                    fontSize = 13.sp,
                    color = Ink,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Button(
                onClick = { retryTick++ },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Blue)
            ) {
                Text("Try again", fontSize = 16.sp)
            }
            return@Column
        }

        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardBg),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sign up / Sign in toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SoftBlueCard, RoundedCornerShape(50))
                        .padding(4.dp)
                ) {
                    listOf(true to "Create account", false to "Sign in")
                        .forEach { (mode, label) ->
                            val selected = signUpMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(
                                        if (selected) Blue else Color.Transparent,
                                        RoundedCornerShape(50)
                                    )
                                    .heightIn(min = 44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                TextButton(
                                    onClick = {
                                        signUpMode = mode
                                        error = null
                                        notice = null
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        label,
                                        color = if (selected) Color.White else DeepBlue,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                }

                // Google sign-in (v0.7), prominent above email.
                OutlinedButton(
                    onClick = { submitGoogle() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF1F2430)
                    )
                ) {
                    Text(
                        "G",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF4285F4)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Continue with Google",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        Modifier.weight(1f).height(1.dp)
                            .background(Muted.copy(alpha = 0.35f))
                    )
                    Text(
                        "  or with email  ",
                        fontSize = 12.sp,
                        color = Muted
                    )
                    Box(
                        Modifier.weight(1f).height(1.dp)
                            .background(Muted.copy(alpha = 0.35f))
                    )
                }

                if (signUpMode) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Your name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password
                    ),
                    trailingIcon = {
                        TextButton(onClick = { showPassword = !showPassword }) {
                            Text(if (showPassword) "Hide" else "Show", fontSize = 12.sp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = consent,
                        onCheckedChange = { consent = it }
                    )
                    Text(
                        "I agree that TingDong stores my name, email, " +
                            "sign-in method, and account dates to run " +
                            "my account — including the name and email " +
                            "Google shares when I continue with Google. " +
                            "My translations and voice stay on my phone. " +
                            "Privacy policy: coming with the public release.",
                        fontSize = 12.sp,
                        color = Muted,
                        modifier = Modifier.weight(1f)
                    )
                }

                error?.let {
                    Text(it, color = ListenRed, fontSize = 13.sp)
                }
                notice?.let {
                    Text(it, color = DeepBlue, fontSize = 13.sp)
                }

                Button(
                    onClick = { submit() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Blue)
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        if (signUpMode) "Create free account" else "Sign in",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!signUpMode) {
                    TextButton(
                        onClick = {
                            AuthValidation.emailError(email)?.let {
                                error = it
                                return@TextButton
                            }
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    FirebaseAuthClient
                                        .sendPasswordReset(context, email)
                                    notice = "Password reset email sent — " +
                                        "check your inbox."
                                } catch (e: Exception) {
                                    error = "Could not send the reset email. " +
                                        "Check your connection and email."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Forgot password?", fontSize = 13.sp)
                    }
                }
            }
        }

        Text(
            "Sign-in needs internet once. Translation, speaking, and " +
                "Mandarin listening stay 100% offline.",
            fontSize = 12.sp,
            color = Muted,
            textAlign = TextAlign.Center
        )
    }
}

/** Signed-in profile: identity, sign out, delete account. */
@Composable
internal fun ProfileScreen(
    session: AuthSession,
    onBack: () -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        TingDongMark()
        Text(
            session.name.ifBlank { "TingDong user" },
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Ink
        )
        Text(session.email, fontSize = 14.sp, color = Muted)
        Text(
            "Signed in with " + AuthValidation.providerLabel(session.provider),
            fontSize = 12.sp,
            color = Muted
        )
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SoftBlueCard),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "You're signed in. Translation, speaking, and Mandarin " +
                    "listening work fully offline — your account syncs " +
                    "only when you're online.",
                fontSize = 13.sp,
                color = Ink,
                modifier = Modifier.padding(14.dp)
            )
        }
        error?.let { Text(it, color = ListenRed, fontSize = 13.sp) }
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue)
        ) {
            Text("Back to translator", fontSize = 16.sp)
        }
        OutlinedButton(
            onClick = {
                FirebaseAuthClient.signOut(context)
                onSignedOut()
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text("Sign out")
        }
        CrashLogSection()
        if (!confirmingDelete) {
            TextButton(onClick = { confirmingDelete = true }) {
                Text("Delete my account", color = ListenRed, fontSize = 13.sp)
            }
        } else {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = WarmCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (session.provider == "password") {
                            "This permanently deletes your TingDong " +
                                "account and profile. Enter your " +
                                "password to confirm."
                        } else {
                            "This permanently deletes your TingDong " +
                                "account and profile."
                        },
                        fontSize = 13.sp,
                        color = Ink
                    )
                    if (session.provider == "password") OutlinedTextField(
                        value = deletePassword,
                        onValueChange = { deletePassword = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    FirebaseAuthClient.deleteAccount(
                                        context, session, deletePassword
                                    )
                                    onSignedOut()
                                } catch (e: AuthException) {
                                    error = e.message
                                } catch (e: Exception) {
                                    error = "Could not delete the account. " +
                                        "Check your connection and password."
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        enabled = !busy && (session.provider != "password" ||
                            deletePassword.isNotEmpty()),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ListenRed
                        )
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Permanently delete account")
                    }
                    TextButton(onClick = { confirmingDelete = false }) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

/** Owner build profile: admin identity, no account. */
@Composable
internal fun OwnerProfileScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        TingDongMark()
        Text(
            "Josh · Owner",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Ink
        )
        Text("Admin · owner build", fontSize = 14.sp, color = Muted)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SoftBlueCard),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "This is your private owner build. No sign-up or " +
                    "sign-in is needed, ever — translation, speaking, " +
                    "and Mandarin listening work fully offline.",
                fontSize = 13.sp,
                color = Ink,
                modifier = Modifier.padding(14.dp)
            )
        }
        Button(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Blue)
        ) {
            Text("Back to translator", fontSize = 16.sp)
        }
        CrashLogSection()
    }
}

/**
 * v0.7.1 diagnostics: shows the last crash log (if any) with
 * share/clear, so a delayed crash can be shared for diagnosis instead
 * of guessed at. Contains stack trace only, no private text.
 */
@Composable
internal fun CrashLogSection() {
    val context = LocalContext.current
    var log by remember { mutableStateOf(CrashLog.read(context)) }
    var expanded by remember { mutableStateOf(false) }
    val current = log ?: return
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = WarmCard),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Last crash log saved",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Ink
            )
            Text(
                current.lineSequence().take(4).joinToString("\n"),
                fontSize = 11.sp,
                color = Muted
            )
            if (expanded) {
                Text(current, fontSize = 10.sp, color = Ink)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Hide" else "View crash log")
                }
                OutlinedButton(onClick = {
                    runCatching {
                        val send = android.content.Intent(
                            android.content.Intent.ACTION_SEND
                        ).apply {
                            type = "text/plain"
                            putExtra(
                                android.content.Intent.EXTRA_SUBJECT,
                                "TingDong crash log"
                            )
                            putExtra(android.content.Intent.EXTRA_TEXT, current)
                        }
                        context.startActivity(
                            android.content.Intent.createChooser(
                                send, "Share crash log"
                            )
                        )
                    }
                }) {
                    Text("Share crash log")
                }
                TextButton(onClick = {
                    CrashLog.clear(context)
                    log = null
                }) {
                    Text("Clear", color = ListenRed)
                }
            }
        }
    }
}

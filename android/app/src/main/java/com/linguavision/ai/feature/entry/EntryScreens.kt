package com.linguavision.ai.feature.entry

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import com.linguavision.ai.feature.auth.AuthUiState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.linguavision.ai.core.designsystem.components.BrandLogoMark
import com.linguavision.ai.core.designsystem.components.GlassCard
import com.linguavision.ai.core.designsystem.components.GradientPrimaryButton
import com.linguavision.ai.core.designsystem.components.PreviewModeBanner
import com.linguavision.ai.core.designsystem.components.SecondaryOutlineButton
import com.linguavision.ai.core.designsystem.theme.AccentCyan
import com.linguavision.ai.core.designsystem.theme.AccentCyanBright
import com.linguavision.ai.core.designsystem.theme.AccentPurple
import com.linguavision.ai.core.designsystem.theme.BrandGradientBrush
import com.linguavision.ai.core.designsystem.theme.NavyGlowBackground
import com.linguavision.ai.core.designsystem.theme.NavySurface
import com.linguavision.ai.core.designsystem.theme.NavySurfaceBorder
import com.linguavision.ai.core.designsystem.theme.StatusError
import com.linguavision.ai.core.designsystem.theme.TextMuted
import com.linguavision.ai.core.designsystem.theme.TextPrimary
import com.linguavision.ai.core.designsystem.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Screen 1: Splash
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val scale = remember { Animatable(0.75f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { scale.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
        launch { alpha.animateTo(1f, tween(650)) }
        delay(1350)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .scale(scale.value)
                .alpha(alpha.value)
                .padding(24.dp)
        ) {
            BrandLogoMark(size = 86.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                text = "LinguaVision AI",
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Translate · Dub · Subtitle · Optimize",
                style = MaterialTheme.typography.bodyLarge,
                color = AccentCyanBright
            )
        }
    }
}

private data class OnboardingPage(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val accent: Color
)

// Screen 2: Onboarding
@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    val pages = remember {
        listOf(
            OnboardingPage(
                icon = Icons.Rounded.Translate,
                title = "Break Language Barriers",
                description = "Translate videos into Kannada, Hindi, Tamil, Telugu, English and more—with natural dubbed audio or original voice preserved.",
                accent = AccentPurple
            ),
            OnboardingPage(
                icon = Icons.Rounded.ClosedCaption,
                title = "Independent Styled Subtitles",
                description = "Generate and translate SRT or WebVTT captions separately from voice dubbing. Customize fonts, size, color and position.",
                accent = AccentCyan
            ),
            OnboardingPage(
                icon = Icons.Rounded.Tune,
                title = "Choose Only What You Need",
                description = "Every tool is optional—quality conversion (360p–2160p), device presets, subtitles, and voice translation. Untouched streams stay preserved.",
                accent = AccentCyanBright
            )
        )
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .padding(24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogoMark(size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Text("LinguaVision AI", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "Skip",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
                modifier = Modifier
                    .clickable(onClick = onComplete)
                    .padding(8.dp)
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIndex ->
            val page = pages[pageIndex]
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .background(page.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = page.icon,
                        contentDescription = null,
                        tint = page.accent,
                        modifier = Modifier.size(56.dp)
                    )
                }
                Spacer(Modifier.height(32.dp))
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(pages.size) { i ->
                val active = pagerState.currentPage == i
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(6.dp)
                        .width(if (active) 24.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (active) BrandGradientBrush else androidx.compose.ui.graphics.SolidColor(NavySurfaceBorder))
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        GradientPrimaryButton(
            text = if (pagerState.currentPage == pages.lastIndex) "Get Started" else "Next",
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                if (pagerState.currentPage == pages.lastIndex) {
                    onComplete()
                } else {
                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                }
            }
        )
        Spacer(Modifier.height(16.dp))
    }
}

// Screen 3: Login
@Composable
fun LoginScreen(
    authState: AuthUiState = AuthUiState(),
    onSignIn: (String, String) -> Unit = { _, _ -> },
    onPreviewBypass: () -> Unit,
    onNavigateToSignup: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val displayError = localError ?: authState.errorMessage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BrandLogoMark(size = 58.dp)
        Spacer(Modifier.height(18.dp))
        Text("Welcome Back", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign in to manage your translations, subtitles, and downloads.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(18.dp))
        PreviewModeBanner(
            if (authState.isSupabaseConfigured) {
                "Connected to hosted Supabase Auth. FastAPI video workers require Docker/backend runtime."
            } else {
                "Supabase Auth is not configured in BuildConfig — use UI Preview Mode below."
            }
        )
        Spacer(Modifier.height(20.dp))

        LinguaTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            label = "Email address",
            leadingIcon = Icons.Rounded.Email,
            keyboardType = KeyboardType.Email
        )
        Spacer(Modifier.height(14.dp))
        LinguaTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            label = "Password",
            leadingIcon = Icons.Rounded.Lock,
            isPassword = true,
            passwordVisible = showPassword,
            onTogglePassword = { showPassword = !showPassword }
        )
        if (displayError != null) {
            Spacer(Modifier.height(10.dp))
            Text(displayError, style = MaterialTheme.typography.bodyMedium, color = StatusError)
        }
        Spacer(Modifier.height(22.dp))
        if (authState.isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(color = AccentCyanBright, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Signing in...", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            GradientPrimaryButton(
                text = if (authState.isSupabaseConfigured) "Sign In" else "Sign In (Unavailable)",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!email.contains("@") || password.length < 6) {
                        localError = "Enter a valid email and at least 6 characters."
                    } else {
                        onSignIn(email, password)
                    }
                }
            )
        }
        Spacer(Modifier.height(12.dp))
        SecondaryOutlineButton(
            text = "Continue in UI Preview (Backend Offline)",
            modifier = Modifier.fillMaxWidth(),
            enabled = !authState.isLoading,
            onClick = onPreviewBypass
        )
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Text("Don't have an account? ", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "Sign up",
                style = MaterialTheme.typography.labelLarge,
                color = AccentCyanBright,
                modifier = Modifier.clickable(onClick = onNavigateToSignup)
            )
        }
    }
}

// Screen 4: Signup
@Composable
fun SignupScreen(
    authState: AuthUiState = AuthUiState(),
    onSignUp: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToLogin: () -> Unit
) {
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    val displayError = localError ?: authState.errorMessage

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyGlowBackground)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = AccentCyanBright,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text("Create Account", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Start with a Free account and configurable processing limits.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(18.dp))
        PreviewModeBanner(
            if (authState.isSupabaseConfigured) {
                "Connected to hosted Supabase Auth. Starter Free plan is auto-created on signup."
            } else {
                "Supabase Auth is not configured in BuildConfig."
            }
        )
        Spacer(Modifier.height(20.dp))

        LinguaTextField(
            value = fullName,
            onValueChange = { fullName = it; localError = null },
            label = "Full name",
            leadingIcon = Icons.Rounded.Person
        )
        Spacer(Modifier.height(14.dp))
        LinguaTextField(
            value = email,
            onValueChange = { email = it; localError = null },
            label = "Email address",
            leadingIcon = Icons.Rounded.Email,
            keyboardType = KeyboardType.Email
        )
        Spacer(Modifier.height(14.dp))
        LinguaTextField(
            value = password,
            onValueChange = { password = it; localError = null },
            label = "Password (min 8 chars)",
            leadingIcon = Icons.Rounded.Lock,
            isPassword = true,
            passwordVisible = showPassword,
            onTogglePassword = { showPassword = !showPassword }
        )
        if (displayError != null) {
            Spacer(Modifier.height(10.dp))
            Text(displayError, style = MaterialTheme.typography.bodyMedium, color = StatusError)
        }
        if (authState.infoMessage != null) {
            Spacer(Modifier.height(10.dp))
            Text(authState.infoMessage, style = MaterialTheme.typography.bodyMedium, color = AccentCyanBright)
        }
        Spacer(Modifier.height(22.dp))
        if (authState.isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(color = AccentCyanBright, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Creating account...", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            GradientPrimaryButton(
                text = if (authState.isSupabaseConfigured) "Create Account" else "Sign Up (Unavailable)",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (fullName.isBlank() || !email.contains("@") || password.length < 8) {
                        localError = "Enter your name, a valid email, and an 8+ character password."
                    } else {
                        onSignUp(fullName, email, password)
                    }
                }
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Text("Already have an account? ", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "Log in",
                style = MaterialTheme.typography.labelLarge,
                color = AccentCyanBright,
                modifier = Modifier.clickable(onClick = onNavigateToLogin)
            )
        }
    }
}

@Composable
fun LinguaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    leadingIcon: ImageVector? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePassword: (() -> Unit)? = null,
    singleLine: Boolean = true,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        label = { Text(label) },
        leadingIcon = leadingIcon?.let {
            { Icon(it, contentDescription = null, tint = AccentCyanBright) }
        },
        trailingIcon = if (isPassword && onTogglePassword != null) {
            {
                IconButton(onClick = onTogglePassword) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Toggle password",
                        tint = TextMuted
                    )
                }
            }
        } else {
            null
        },
        visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentCyan,
            unfocusedBorderColor = NavySurfaceBorder,
            focusedContainerColor = NavySurface,
            unfocusedContainerColor = NavySurface,
            focusedLabelColor = AccentCyanBright,
            unfocusedLabelColor = TextSecondary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = AccentCyanBright
        )
    )
}

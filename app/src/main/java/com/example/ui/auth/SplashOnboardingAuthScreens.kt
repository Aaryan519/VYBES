package com.example.ui.auth

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.MediaUtils
import com.example.data.VybesMediaImage
import com.example.data.model.UserProfile
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.VybesGradients
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VybesSplashScreen(onFinished: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "splash")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    LaunchedEffect(Unit) {
        delay(450)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_vybes_hero_1796054990654),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.45f
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_vybes_icon_1796054987332),
                contentDescription = "Vybes emblem",
                modifier = Modifier
                    .size(104.dp)
                    .scale(pulse)
                    .clip(RoundedCornerShape(28.dp))
                    .border(2.dp, VybesGradients.PrimaryNeon, RoundedCornerShape(28.dp)),
                contentScale = ContentScale.Crop
            )
            Text(
                text = "VYBES",
                style = MaterialTheme.typography.displayLarge,
                letterSpacing = 6.sp,
                color = Color.White
            )
            Text(
                text = "YOUR LIFE. YOUR MUSIC. YOUR VIBE.",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                color = ElectricGreen,
                textAlign = TextAlign.Center
            )
        }
    }
}

private data class OnboardingSlide(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val drawableRes: Int
)

@Composable
fun VybesAuthAndOnboardingScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var showAuthCard by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val slides = remember {
        listOf(
            OnboardingSlide(
                title = "Share Moments With Sound",
                subtitle = "Post photos, multi-slide carousels, 24-hour stories, and vertical reels with live VYBES MUSIC track cards.",
                icon = Icons.Rounded.AutoAwesome,
                drawableRes = R.drawable.img_vybes_hero_1796054990654
            ),
            OnboardingSlide(
                title = "VYBES MUSIC Streaming",
                subtitle = "Every Beat Has a Story. Stream full tracks with synced lyrics, equalizer, custom playlists, Artist Studio, and Listen Together rooms.",
                icon = Icons.Rounded.GraphicEq,
                drawableRes = R.drawable.img_music_banner_1796054986973
            ),
            OnboardingSlide(
                title = "Communities & Real-Time Chat",
                subtitle = "Join Hip-Hop, Electronic, Indie, and Bollywood music communities and message friends in real time.",
                icon = Icons.Rounded.Groups,
                drawableRes = R.drawable.img_community_electronic_1796054990247
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { slides.size })

    // Silent startup check for returning authorized Google accounts
    LaunchedEffect(Unit) {
        AuthManager.attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        Image(
            painter = painterResource(id = slides[pagerState.currentPage].drawableRes),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = 0.55f
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(VybesGradients.DarkScrim)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_vybes_icon_1796054987332),
                        contentDescription = "Vybes icon",
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Text(
                        text = "VYBES",
                        style = MaterialTheme.typography.titleLarge,
                        letterSpacing = 3.sp,
                        color = Color.White
                    )
                }
                if (!showAuthCard) {
                    TextButton(
                        onClick = { showAuthCard = true },
                        modifier = Modifier.testTag("skip_onboarding_button")
                    ) {
                        Text("Sign In", color = ElectricGreen)
                    }
                }
            }

            if (!showAuthCard) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxWidth()
                    ) { index ->
                        val slide = slides[index]
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = NeonPurple.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = slide.icon,
                                    contentDescription = null,
                                    tint = ElectricGreen,
                                    modifier = Modifier.padding(14.dp).size(26.dp)
                                )
                            }
                            Text(
                                text = slide.title,
                                style = MaterialTheme.typography.displayMedium,
                                color = Color.White
                            )
                            Text(
                                text = slide.subtitle,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        slides.indices.forEach { idx ->
                            val selected = pagerState.currentPage == idx
                            Box(
                                modifier = Modifier
                                    .height(6.dp)
                                    .width(if (selected) 28.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) ElectricGreen else Color.White.copy(alpha = 0.3f))
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (pagerState.currentPage < slides.lastIndex) {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            } else {
                                showAuthCard = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("onboarding_next_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonPurple)
                    ) {
                        Text(
                            text = if (pagerState.currentPage < slides.lastIndex) "Next" else "Get Started",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Welcome to VYBES",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Your Life. Your Music. Your Vibe. Sign in securely with your Google account to sync your profile, feed, messages, and VYBES MUSIC listening rooms.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        if (!errorMessage.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMessage!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Button(
                            onClick = {
                                errorMessage = null
                                isSigningIn = true
                                AuthManager.onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isSigningIn = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isSigningIn = false
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = {
                                        isSigningIn = false
                                    }
                                )
                            },
                            enabled = !isSigningIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("google_sign_in_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricGreen,
                                contentColor = Color(0xFF052E16)
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp)
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = Color(0xFF052E16),
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Continue with Google",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Text(
                            text = "Protected by Firebase Authentication & Zero-Trust Cloud Security Rules.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CompleteProfileSetupScreen(
    initialProfile: UserProfile,
    initialDob: String = "",
    initialGender: String = "",
    onCheckUsernameAvailable: suspend (String) -> Boolean,
    onSave: (
        username: String,
        displayName: String,
        bio: String,
        dob: String,
        gender: String,
        avatarUrl: String,
        genres: List<String>
    ) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var username by remember { mutableStateOf(initialProfile.username) }
    var displayName by remember { mutableStateOf(initialProfile.displayName) }
    var bio by remember { mutableStateOf(initialProfile.bio) }
    var dateOfBirth by remember { mutableStateOf(initialDob) }
    var genderSelection by remember {
        mutableStateOf(
            when (initialGender) {
                "Male", "Female", "Non-binary", "Prefer not to say" -> initialGender
                "" -> ""
                else -> "Custom"
            }
        )
    }
    var customGender by remember {
        mutableStateOf(
            if (initialGender.isNotBlank() && initialGender !in listOf("Male", "Female", "Non-binary", "Prefer not to say")) {
                initialGender
            } else ""
        )
    }
    var avatarDataUri by remember { mutableStateOf(initialProfile.avatarUrl) }
    var selectedGenres by remember { mutableStateOf(initialProfile.favoriteGenres.toSet()) }
    var isUploading by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var usernameTakenError by remember { mutableStateOf<String?>(null) }

    val effectiveGender = if (genderSelection == "Custom") customGender.trim() else genderSelection
    val cleanUserId = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "")
    val hasValidProfilePic = avatarDataUri.isNotBlank()
    val genresList = listOf("Hip-Hop", "Electronic", "Pop", "Indie", "Bollywood", "Rock", "R&B", "Classical", "Lo-Fi")
    val genderOptions = listOf("Male", "Female", "Non-binary", "Prefer not to say", "Custom")

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                isUploading = true
                MediaUtils.uriToCompressedDataUri(context, uri)?.let { avatarDataUri = it }
                isUploading = false
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = androidx.compose.material3.rememberDatePickerState()
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                                timeZone = java.util.TimeZone.getTimeZone("UTC")
                            }
                            dateOfBirth = fmt.format(java.util.Date(millis))
                        }
                        showDatePicker = false
                    }
                ) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            androidx.compose.material3.DatePicker(state = datePickerState)
        }
    }

    val isFormComplete = cleanUserId.length >= 3 &&
        displayName.trim().isNotBlank() &&
        hasValidProfilePic &&
        dateOfBirth.trim().length >= 8 &&
        effectiveGender.isNotBlank() &&
        !isUploading &&
        !isSaving

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Complete Your Profile", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "Set your unique User ID, full name, profile picture, date of birth, and gender to get started on VYBES.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Mandatory Profile Picture
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .border(2.5.dp, VybesGradients.PrimaryNeon, CircleShape)
                        .clickable {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("setup_avatar_picker"),
                    contentAlignment = Alignment.Center
                ) {
                    VybesMediaImage(
                        url = avatarDataUri,
                        contentDescription = "Profile picture",
                        modifier = Modifier.fillMaxSize(),
                        fallbackDrawable = R.drawable.img_vybes_icon_1796054987332
                    )
                    if (isUploading) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("setup_choose_photo_button")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasValidProfilePic) "Change Profile Picture" else "Choose Profile Picture *")
                }
                if (!hasValidProfilePic) {
                    Text(
                        text = "Profile picture is required",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Mandatory User ID
            OutlinedTextField(
                value = username,
                onValueChange = {
                    username = it.lowercase().replace(Regex("[^a-z0-9_.]"), "").take(30)
                    usernameTakenError = null
                },
                label = { Text("User ID *") },
                prefix = { Text("@") },
                supportingText = {
                    when {
                        usernameTakenError != null -> Text(usernameTakenError!!, color = MaterialTheme.colorScheme.error)
                        cleanUserId.length < 3 -> Text("At least 3 characters (letters, numbers, _ or .)")
                        else -> Text("Your unique handle: @$cleanUserId", color = ElectricGreen)
                    }
                },
                isError = usernameTakenError != null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("setup_username_input")
            )

            // Mandatory Full Name
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(60) },
                label = { Text("Full Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("setup_fullname_input")
            )

            // Mandatory Date of Birth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = dateOfBirth,
                    onValueChange = { dateOfBirth = it.take(10) },
                    label = { Text("Date of Birth *") },
                    placeholder = { Text("YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("setup_dob_input")
                )
                androidx.compose.material3.OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.height(54.dp).testTag("setup_dob_picker_button")
                ) {
                    Text("Calendar")
                }
            }

            // Mandatory Gender
            Text("Gender *", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                genderOptions.forEach { option ->
                    FilterChip(
                        selected = genderSelection == option,
                        onClick = { genderSelection = option },
                        label = { Text(option) },
                        modifier = Modifier.testTag("setup_gender_${option.lowercase().replace(" ", "_")}")
                    )
                }
            }
            if (genderSelection == "Custom") {
                OutlinedTextField(
                    value = customGender,
                    onValueChange = { customGender = it.take(40) },
                    label = { Text("Specify Gender *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_custom_gender_input")
                )
            }

            // Optional Bio & Genres
            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(250) },
                label = { Text("Bio (optional)") },
                placeholder = { Text("Tell people about your vibe & music taste") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Favorite Music Genres (optional)", style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                genresList.forEach { genre ->
                    val chosen = selectedGenres.contains(genre)
                    FilterChip(
                        selected = chosen,
                        onClick = {
                            selectedGenres = if (chosen) selectedGenres - genre else selectedGenres + genre
                        },
                        label = { Text(genre) }
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Button(
                onClick = {
                    scope.launch {
                        isSaving = true
                        usernameTakenError = null
                        val available = onCheckUsernameAvailable(cleanUserId)
                        if (!available) {
                            usernameTakenError = "User ID @$cleanUserId is already taken. Try another."
                            isSaving = false
                            return@launch
                        }
                        onSave(
                            cleanUserId,
                            displayName.trim(),
                            bio.trim(),
                            dateOfBirth.trim(),
                            effectiveGender,
                            avatarDataUri,
                            selectedGenres.toList()
                        )
                        isSaving = false
                    }
                },
                enabled = isFormComplete,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("complete_profile_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = Color(0xFF052E16))
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color(0xFF052E16))
                } else {
                    Text("Save & Continue to VYBES", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

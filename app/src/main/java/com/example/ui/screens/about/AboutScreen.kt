package com.example.ui.screens.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit,
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToAssistant: () -> Unit = {},
    onNavigateToLearn: () -> Unit = {}
) {
    val isDark = ThemeState.isDarkMode
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var showDeveloperPhotoDialog by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }

    val playStoreUrl = "https://play.google.com/store/apps/details?id=com.mhdsissaogo.bibliobf.com"
    val shareText = "Rejoins-moi sur BiblioBF pour réviser gratuitement les cours, annales, sujets officiels et romans scolaires du Burkina Faso ! 📚 Télécharge l'application sur le Play Store : $playStoreUrl"

    fun copyNumber(label: String, number: String) {
        val cleanNumber = number.replace(" ", "")
        clipboardManager.setText(AnnotatedString(cleanNumber))
        Toast.makeText(context, "$label copié : $number", Toast.LENGTH_SHORT).show()
        coroutineScope.launch {
            snackbarHostState.showSnackbar("Numéro $label copié : $number")
        }
    }

    fun openDialer(ussdCode: String, operatorName: String) {
        try {
            val encodedHash = Uri.encode("#")
            val uriString = "tel:" + ussdCode.replace("#", encodedHash)
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse(uriString)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            Toast.makeText(context, "Composeur ouvert avec le code $operatorName", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            copyNumber(operatorName, ussdCode)
        }
    }

    fun shareApp() {
        try {
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, shareText)
                type = "text/plain"
            }
            val shareIntent = Intent.createChooser(sendIntent, "Partager BiblioBF via...")
            context.startActivity(shareIntent)
        } catch (_: Exception) {
            clipboardManager.setText(AnnotatedString(shareText))
            Toast.makeText(context, "Lien copié dans le presse-papiers !", Toast.LENGTH_SHORT).show()
        }
    }

    LiquidGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "À propos",
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .testTag("btn_about_back")
                                .padding(start = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowBack,
                                contentDescription = "Retour",
                                tint = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    )
                )
            }
        ) { paddingValues ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testTag("screen_about"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. CARTE LOGO & IDENTITÉ
                item {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(LiquidBlueGradient)
                                    .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(22.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.icone_biblio_bf),
                                    contentDescription = "Logo BiblioBF",
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)),
                                    contentScale = ContentScale.Fit
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Biblio",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                                Text(
                                    text = "BF",
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ElectricBlueGlow
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = "L'application d'apprentissage et d'annales scolaires du Burkina Faso",
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }

                // 1B. CARTE BUT & OBJECTIF DE L'APPLICATION
                item {
                    val purposeText = "BiblioBF rassemble au même endroit tous vos cours, devoirs, fiches de révision et sujets d'examens corrigés pour chaque classe au Burkina Faso. Vous pouvez enregistrer vos leçons pour les relire tranquillement à la maison même sans connexion internet, vous entraîner avec des quiz rapides et recevoir des explications simples pas à pas dès qu'un exercice vous bloque."
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_about_purpose"),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(ElectricBluePrimary.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.TrackChanges,
                                        contentDescription = null,
                                        tint = ElectricBlueGlow,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "But & Objectif",
                                        fontSize = 15.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Text(
                                        text = "À quoi sert BiblioBF",
                                        fontSize = 11.5.sp,
                                        color = ElectricBlueGlow,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            Text(
                                text = purposeText,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Triple("Documents", Icons.Filled.MenuBook, onNavigateToLibrary),
                                    Triple("Aide scolaire", Icons.Filled.AutoAwesome, onNavigateToAssistant),
                                    Triple("Quiz", Icons.Filled.Quiz, onNavigateToLearn)
                                ).forEach { (label, icon, action) ->
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isDark) Color(0x2238BDF8) else Color(0xFFF0F9FF),
                                        border = BorderStroke(
                                            1.dp,
                                            if (ThemeState.highContrast) (if (isDark) Color.White else Color.Black)
                                            else ElectricBlueGlow.copy(alpha = 0.25f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(onClick = action)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = label,
                                                tint = ElectricBlueGlow,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = label,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. CARTE DÉVELOPPEUR & CRÉATEUR (AVEC PHOTO AGRANDISSABLE ET TEXTE SANS "")
                item {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                // Photo cliquable pour agrandissement
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(LiquidBlueGradient)
                                        .border(2.5.dp, ElectricBlueGlow, CircleShape)
                                        .clickable { showDeveloperPhotoDialog = true }
                                        .testTag("avatar_developer_clickable"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.createur_image),
                                        contentDescription = "Photo de Mohamed Mahi Sissaogo (Toucher pour agrandir)",
                                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                    // Petit badge zoom
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(ElectricBluePrimary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ZoomIn,
                                            contentDescription = "Agrandir",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Créateur & Développeur",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ElectricBlueGlow,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Mohamed Mahi Sissaogo",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Kaya, Burkina Faso",
                                        fontSize = 12.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Texte de présentation nettoyé (SANS GUILLEMETS) avec parfaite lisibilité jour/nuit
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isDark) Color(0x331E293B) else Color(0x22007AFF),
                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Je suis Mohamed Mahi Sissaogo, un jeune élève de Kaya, au Burkina Faso, passionné par l'informatique, la robotique, la programmation et les nouvelles technologies. Je développe cette application avec l'objectif de créer un outil d'étude utile, fiable et accessible.",
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }

                // 3. BOUTONS D'ACTION PROPRES ET ORGANISÉS (Soutenir, Partager, Site web)
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // A. BOUTON PRINCIPAL : SOUTENIR LE PROJET (Ouvre le panneau dédié)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDark) Color(0xFF2E1C20) else Color(0xFFFFF1F2),
                            border = BorderStroke(1.5.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showSupportDialog = true }
                                .testTag("btn_open_support_panel")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFEF4444).copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.VolunteerActivism,
                                            contentDescription = null,
                                            tint = Color(0xFFEF4444),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Soutenir le projet BiblioBF",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) Color(0xFFFECDD3) else Color(0xFF9F1239)
                                        )
                                        Text(
                                            text = "Orange Money, Moov, Wave, Sank & contact",
                                            fontSize = 11.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFEF4444)
                                ) {
                                    Text(
                                        text = "Ouvrir",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        // B. BOUTON PARTAGER L'APPLICATION (AVEC LE VRAI LIEN PLAY STORE)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDark) Color(0xFF1E2E42) else Color(0xFFE0F2FE),
                            border = BorderStroke(1.5.dp, ElectricBluePrimary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { shareApp() }
                                .testTag("btn_share_app_official")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(ElectricBluePrimary.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Share,
                                            contentDescription = null,
                                            tint = ElectricBlueGlow,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Partager l'application",
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) SkyBlueLight else AcademicBluePrimary
                                        )
                                        Text(
                                            text = "Partager le lien Play Store avec vos camarades",
                                            fontSize = 11.5.sp,
                                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                                        )
                                    }
                                }

                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = ElectricBlueGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // C. SITE WEB OFFICIEL
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isDark) Color(0x221E293B) else Color(0x15007AFF),
                            border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://bibliobf.netlify.app")).apply {
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {}
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(ElectricBluePrimary.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Public,
                                            contentDescription = null,
                                            tint = ElectricBlueGlow,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Site Web Officiel",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                        Text(
                                            text = "bibliobf.netlify.app",
                                            fontSize = 11.5.sp,
                                            color = ElectricBlueGlow
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.OpenInNew,
                                    contentDescription = null,
                                    tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }

                // 4. MISSION & OBJECTIFS
                item {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Flag,
                                    contentDescription = null,
                                    tint = BibliobfYellow,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Notre Mission",
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "BiblioBF a pour vocation d'accompagner chaque élève du Burkina Faso vers la réussite scolaire, en offrant un accès simple, rapide et complet aux cours, annales, sujets d'examens officiels (BEPC, BAC) et corrigés rédigés selon le programme national.",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = if (isDark) DarkTextSecondary else LightTextSecondary
                            )
                        }
                    }
                }

                // 5. PILIERS DU PROJET
                item {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Piliers du Projet",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            AboutPillarRow(
                                icon = Icons.Filled.School,
                                title = "Conformité Pédagogique",
                                description = "Documents rigoureusement alignés sur les programmes officiels du Burkina Faso.",
                                isDark = isDark
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            AboutPillarRow(
                                icon = Icons.Filled.OfflineBolt,
                                title = "Accessibilité & Mode Hors-Ligne",
                                description = "Possibilité d'enregistrer et de consulter ses cours et devoirs partout, même sans connexion internet.",
                                isDark = isDark
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            AboutPillarRow(
                                icon = Icons.Filled.Lightbulb,
                                title = "Innovation & Entraide",
                                description = "Un apprentissage moderne au service des élèves et enseignants.",
                                isDark = isDark
                            )
                        }
                    }
                }

                // 6. BOUTON EN BAS : POLITIQUE DE CONFIDENTIALITÉ (Ouvre la page intégrée)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0xFF132B22) else Color(0xFFECFDF5),
                        border = BorderStroke(1.5.dp, Color(0xFF10B981).copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { showPrivacyPolicyDialog = true }
                            .testTag("btn_open_privacy_policy")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981).copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Politique de Confidentialité",
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) Color(0xFFA7F3D0) else Color(0xFF065F46)
                                    )
                                    Text(
                                        text = "Protection des données des élèves & conformité",
                                        fontSize = 11.5.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 7. FOOTER
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "BiblioBF • Édition Éducation Burkina Faso",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary
                        )
                        Text(
                            text = "Fait avec passion à Kaya 🇧🇫",
                            fontSize = 11.sp,
                            color = ElectricBlueGlow
                        )
                    }
                }
            }
        }
    }

    // =========================================================================
    // MODALE 1 : PHOTO AGRANDIE DU DÉVELOPPEUR
    // =========================================================================
    if (showDeveloperPhotoDialog) {
        Dialog(
            onDismissRequest = { showDeveloperPhotoDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable { showDeveloperPhotoDialog = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .clickable(enabled = false) {}
                ) {
                    Box(
                        modifier = Modifier
                            .size(280.dp)
                            .shadow(24.dp, shape = CircleShape)
                            .clip(CircleShape)
                            .background(LiquidBlueGradient)
                            .border(4.dp, ElectricBlueGlow, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.createur_image),
                            contentDescription = "Photo Mohamed Mahi Sissaogo",
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = "Mohamed Mahi Sissaogo",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White
                    )

                    Text(
                        text = "Créateur & Développeur de BiblioBF • Kaya, BF",
                        fontSize = 13.sp,
                        color = Color(0xFFCBD5E1)
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = { showDeveloperPhotoDialog = false },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Fermer", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // =========================================================================
    // MODALE 2 : PANNEAU DÉDIÉ 'SOUTENIR LE PROJET BIBLIOBF'
    // =========================================================================
    if (showSupportDialog) {
        AlertDialog(
            onDismissRequest = { showSupportDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF4444).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VolunteerActivism,
                            contentDescription = null,
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Soutenir BiblioBF",
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                }
            },
            text = {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0x221E293B) else Color(0x1210B981),
                        border = BorderStroke(0.8.dp, Color(0xFF10B981).copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Transparence & Gratuité : L'accès à tous les cours et annales de BiblioBF est 100% libre et gratuit. Aucun achat ni don n'est obligatoire. Ces coordonnées permettent aux mécènes et partenaires d'aider bénévolement aux frais d'hébergement.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = if (isDark) DarkTextSecondary else LightTextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    // Contact direct rapide
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Color(0x221E293B) else Color(0x18007AFF),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Numéros officiels (toucher pour copier) :",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                                    border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { copyNumber("Contact", "50 18 72 47") }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text("50 18 72 47", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(11.dp), tint = ElectricBlueGlow)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isDark) Color(0xFF1E293B) else Color.White,
                                    border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { copyNumber("Contact", "46 16 09 86") }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text("46 16 09 86", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = ElectricBlueGlow)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(11.dp), tint = ElectricBlueGlow)
                                    }
                                }
                            }
                        }
                    }

                    // 1. Orange Money
                    DonationUssdMethodCard(
                        title = "Orange Money",
                        brandColor = Color(0xFFFF7900),
                        recipientNumber = "50 18 72 47",
                        ussdCode = "*144*2*1*46160986#",
                        isDark = isDark,
                        onDial = { openDialer("*144*2*1*46160986#", "Orange Money") },
                        onCopy = { copyNumber("Orange Money (50 18 72 47)", "50 18 72 47") },
                        onCopyUssd = { copyNumber("Code USSD Orange Money", "*144*2*1*46160986#") },
                        testTagPrefix = "orange_money"
                    )

                    // 2. Moov Money
                    DonationUssdMethodCard(
                        title = "Moov Money",
                        brandColor = Color(0xFF007DC5),
                        recipientNumber = "50 18 72 47",
                        ussdCode = "*555*2*1*50187247#",
                        isDark = isDark,
                        onDial = { openDialer("*555*2*1*50187247#", "Moov Money") },
                        onCopy = { copyNumber("Moov Money (50 18 72 47)", "50 18 72 47") },
                        onCopyUssd = { copyNumber("Code USSD Moov Money", "*555*2*1*50187247#") },
                        testTagPrefix = "moov_money"
                    )

                    // 3. Wave
                    DonationCopyMethodCard(
                        title = "Wave",
                        brandColor = Color(0xFF1DC3F2),
                        transferNumber = "46 16 09 86",
                        isDark = isDark,
                        onCopyNumber = { copyNumber("Wave", "46 16 09 86") },
                        testTagPrefix = "wave"
                    )

                    // 4. Sank Money
                    DonationCopyMethodCard(
                        title = "Sank Money",
                        brandColor = Color(0xFF059669),
                        transferNumber = "46 16 09 86",
                        isDark = isDark,
                        onCopyNumber = { copyNumber("Sank Money", "46 16 09 86") },
                        testTagPrefix = "sank_money"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSupportDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Fermer", fontWeight = FontWeight.Bold)
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = if (isDark) DarkGlassSurface else LightGlassSurface
        )
    }

    // =========================================================================
    // MODALE 3 : POLITIQUE DE CONFIDENTIALITÉ COMPLÈTE ET PROPRE
    // =========================================================================
    if (showPrivacyPolicyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyPolicyDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Politique de Confidentialité",
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                    )
                }
            },
            text = {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "BiblioBF s'engage fermement à respecter et protéger la vie privée des élèves, parents et enseignants du Burkina Faso en accord avec les standards Google Play.",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                    )

                    PrivacySectionItem(
                        icon = Icons.Filled.School,
                        title = "1. Données scolaires",
                        description = "Votre profil d'étude (classe, série, établissement) sert uniquement à vous proposer les devoirs, fiches et annales adaptés à votre cursus.",
                        color = ElectricBluePrimary,
                        isDark = isDark
                    )

                    PrivacySectionItem(
                        icon = Icons.Filled.Lock,
                        title = "2. Zéro revente de données",
                        description = "Aucune information personnelle n'est vendue, louée ni partagée avec des régies publicitaires. Aucune publicité ciblée n'est affichée.",
                        color = Color(0xFF10B981),
                        isDark = isDark
                    )

                    PrivacySectionItem(
                        icon = Icons.Filled.CameraAlt,
                        title = "3. Autorisations & Mode Hors-Ligne",
                        description = "• Appareil photo : uniquement pour numériser vos devoirs lors de vos scans.\n• Stockage : pour lire vos PDF téléchargés 100% hors-ligne sans connexion internet.",
                        color = Color(0xFFF59E0B),
                        isDark = isDark
                    )

                    PrivacySectionItem(
                        icon = Icons.Filled.DeleteForever,
                        title = "4. Suppression de compte",
                        description = "Vous pouvez supprimer votre compte et toutes vos données à tout moment depuis les Paramètres (« Supprimer mon compte »).",
                        color = BibliobfRed,
                        isDark = isDark
                    )

                    Button(
                        onClick = {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://bibliobf.netlify.app/privacy")).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {}
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                    ) {
                        Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Consulter la politique complète en ligne", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showPrivacyPolicyDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBluePrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("J'ai compris", fontWeight = FontWeight.Bold)
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = if (isDark) DarkGlassSurface else LightGlassSurface
        )
    }
}

@Composable
private fun PrivacySectionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    color: Color,
    isDark: Boolean
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDark) color.copy(alpha = 0.08f) else color.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = if (isDark) DarkTextSecondary else LightTextSecondary
                )
            }
        }
    }
}

@Composable
private fun AboutPillarRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    isDark: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(ElectricBluePrimary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricBlueGlow,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) DarkTextPrimary else LightTextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = if (isDark) DarkTextSecondary else LightTextSecondary
            )
        }
    }
}

@Composable
private fun DonationUssdMethodCard(
    title: String,
    brandColor: Color,
    recipientNumber: String,
    ussdCode: String,
    isDark: Boolean,
    onDial: () -> Unit,
    onCopy: () -> Unit,
    onCopyUssd: () -> Unit,
    testTagPrefix: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) brandColor.copy(alpha = 0.08f) else brandColor.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, brandColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(brandColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = brandColor,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = brandColor.copy(alpha = 0.15f),
                    border = BorderStroke(0.6.dp, brandColor.copy(alpha = 0.4f)),
                    modifier = Modifier.clickable { onCopy() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = recipientNumber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandColor
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copier",
                            tint = brandColor,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0x331E293B) else Color.White.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, brandColor.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Code USSD direct :",
                            fontSize = 9.sp,
                            color = if (isDark) DarkTextTertiary else LightTextTertiary,
                            maxLines = 1
                        )
                        Text(
                            text = ussdCode,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Black,
                            color = brandColor,
                            maxLines = 1
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onDial,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = brandColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Filled.Phone, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Composer", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }

                        OutlinedButton(
                            onClick = onCopyUssd,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, brandColor),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("Copier", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = brandColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonationCopyMethodCard(
    title: String,
    brandColor: Color,
    transferNumber: String,
    isDark: Boolean,
    onCopyNumber: () -> Unit,
    testTagPrefix: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isDark) brandColor.copy(alpha = 0.08f) else brandColor.copy(alpha = 0.05f),
        border = BorderStroke(1.dp, brandColor.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(brandColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        tint = brandColor,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = brandColor.copy(alpha = 0.15f),
                    border = BorderStroke(0.6.dp, brandColor.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "Transfert direct",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = brandColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0x331E293B) else Color.White.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, brandColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCopyNumber() }
                    .testTag("${testTagPrefix}_number_box")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                            .background(brandColor.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhoneAndroid,
                                contentDescription = null,
                                tint = brandColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Numéro (toucher pour copier) :",
                                fontSize = 9.sp,
                                color = if (isDark) DarkTextTertiary else LightTextTertiary,
                                maxLines = 1
                            )
                            Text(
                                text = transferNumber,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = brandColor,
                                maxLines = 1
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = brandColor.copy(alpha = 0.18f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = "Copier",
                                tint = brandColor,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Copier",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = brandColor
                            )
                        }
                    }
                }
            }
        }
    }
}

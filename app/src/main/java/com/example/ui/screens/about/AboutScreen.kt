package com.example.ui.screens.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onNavigateBack: () -> Unit
) {
    val isDark = ThemeState.isDarkMode
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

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
        } catch (e: Exception) {
            copyNumber(operatorName, ussdCode)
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. APP HEADER BRAND CARD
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
                                Text(
                                    text = " ",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = BibliobfYellow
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

                // 2. CREATOR CARD (Mohamed Mahi Sissaogo)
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
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(LiquidBlueGradient)
                                        .border(2.dp, ElectricBlueGlow, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.createur_image),
                                        contentDescription = "Photo de Mohamed Mahi Sissaogo",
                                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(14.dp))

                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Créateur & Développeur",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = ElectricBlueGlow
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = BibliobfYellow.copy(alpha = 0.2f),
                                            border = BorderStroke(0.8.dp, BibliobfYellow.copy(alpha = 0.6f))
                                        ) {
                                            Text(
                                                text = "Auteur",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = BibliobfYellow,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Mohamed Mahi Sissaogo",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Text(
                                        text = "Kaya, Burkina Faso ",
                                        fontSize = 12.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isDark) Color(0x331E293B) else Color(0x22007AFF),
                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "\"Je suis Mohamed Mahi Sissaogo, un jeune élève de Kaya, au Burkina Faso, passionné par l'informatique, l'intelligence artificielle, la robotique et les nouvelles technologies. Je développe cette application avec l'objectif de créer un assistant intelligent, utile et accessible.\"",
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = if (isDark) DarkTextPrimary else LightTextPrimary,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }

                // 2.bis SOUTENIR BIBLIOBF (Dons)
                item {
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_support_bibliobf"),
                        cornerRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            // Section Header
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFEF4444).copy(alpha = 0.15f))
                                        .border(1.5.dp, Color(0xFFEF4444).copy(alpha = 0.5f), CircleShape),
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

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Soutenir l'Initiative BiblioBF",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Black,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color(0xFF10B981).copy(alpha = 0.18f),
                                            border = BorderStroke(0.8.dp, Color(0xFF10B981).copy(alpha = 0.6f))
                                        ) {
                                            Text(
                                                text = "Initiative Solidaire",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF10B981),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Projet éducatif ouvert pour les élèves du Burkina Faso",
                                        fontSize = 12.sp,
                                        color = if (isDark) DarkTextSecondary else LightTextSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDark) Color(0x221E293B) else Color(0x1210B981),
                                border = BorderStroke(0.8.dp, Color(0xFF10B981).copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Transparence & Gratuité : L'accès à l'intégralité des cours, fiches, corrections et outils de BiblioBF est 100% libre et gratuit. Aucun achat ni don n'est obligatoire. Les coordonnées ci-dessous permettent aux partenaires et mécènes de soutenir bénévolement les coûts d'hébergement ou d'échanger avec l'équipe fondatrice.",
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = if (isDark) DarkTextSecondary else LightTextSecondary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            // TOP CONTACT NUMBERS BANNER
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isDark) Color(0x221E293B) else Color(0x18007AFF),
                                border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.ContactPhone,
                                            contentDescription = null,
                                            tint = ElectricBlueGlow,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Numéros de contact officiels :",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isDark) DarkTextPrimary else LightTextPrimary
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // Number 1: 50 18 72 47
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isDark) Color(0x33334155) else Color.White.copy(alpha = 0.8f),
                                            border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { copyNumber("Contact", "50 18 72 47") }
                                                .testTag("contact_number_50187247")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Phone,
                                                    contentDescription = "Téléphone",
                                                    tint = ElectricBlueGlow,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "50 18 72 47",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = "Copier",
                                                    tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }

                                        // Number 2: 46 16 09 86
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isDark) Color(0x33334155) else Color.White.copy(alpha = 0.8f),
                                            border = BorderStroke(1.dp, ElectricBlueGlow.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { copyNumber("Contact", "46 16 09 86") }
                                                .testTag("contact_number_46160986")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Phone,
                                                    contentDescription = "Téléphone",
                                                    tint = ElectricBlueGlow,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "46 16 09 86",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isDark) DarkTextPrimary else LightTextPrimary
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Icon(
                                                    imageVector = Icons.Filled.ContentCopy,
                                                    contentDescription = "Copier",
                                                    tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = "Coordonnées de soutien bénévole & contact direct :",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) DarkTextPrimary else LightTextPrimary
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // 1. ORANGE MONEY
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

                            Spacer(modifier = Modifier.height(8.dp))

                            // 2. MOOV MONEY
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

                            Spacer(modifier = Modifier.height(8.dp))

                            // 3. WAVE
                            DonationCopyMethodCard(
                                title = "Wave",
                                brandColor = Color(0xFF1DC3F2),
                                transferNumber = "46 16 09 86",
                                isDark = isDark,
                                onCopyNumber = { copyNumber("Wave", "46 16 09 86") },
                                testTagPrefix = "wave"
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            // 4. SANK MONEY
                            DonationCopyMethodCard(
                                title = "Sank Money",
                                brandColor = Color(0xFF059669),
                                transferNumber = "46 16 09 86",
                                isDark = isDark,
                                onCopyNumber = { copyNumber("Sank Money", "46 16 09 86") },
                                testTagPrefix = "sank_money"
                            )
                        }
                    }
                }

                // 3. MISSION & OBJECTIFS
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
                                    fontSize = 16.sp,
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

                // 4. VALEURS FONDAMENTALES
                item {
                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Piliers du Projet",
                                fontSize = 16.sp,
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

                // 5. SITE WEB OFFICIEL
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0x221E293B) else Color(0x15007AFF),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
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
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(ElectricBluePrimary.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = ElectricBlueGlow,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Site Web Officiel",
                                        fontSize = 13.sp,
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
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 5.bis POLITIQUE DE CONFIDENTIALITÉ (Play Store Compliance)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) Color(0x221E293B) else Color(0x1510B981),
                        border = BorderStroke(1.dp, if (isDark) DarkGlassBorder else LightGlassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://bibliobf.netlify.app/privacy")).apply {
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {}
                            }
                            .testTag("btn_about_privacy_policy")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(BibliobfGreenPrimary.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Security,
                                        contentDescription = null,
                                        tint = BibliobfGreenPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Politique de Confidentialité",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDark) DarkTextPrimary else LightTextPrimary
                                    )
                                    Text(
                                        text = "bibliobf.netlify.app/privacy",
                                        fontSize = 11.5.sp,
                                        color = BibliobfGreenPrimary
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = if (isDark) DarkTextTertiary else LightTextTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // 6. FOOTER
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
                            text = "Fait avec passion à Kaya ",
                            fontSize = 11.sp,
                            color = ElectricBlueGlow
                        )
                    }
                }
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
                fontSize = 13.sp,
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
            // Header Row: Operator, Recipient badge with copy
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
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = brandColor.copy(alpha = 0.15f),
                    border = BorderStroke(0.6.dp, brandColor.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .clickable { onCopy() }
                        .testTag("${testTagPrefix}_copy_recipient")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "N° $recipientNumber",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = brandColor
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copier le numéro",
                            tint = brandColor,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Direct Click-to-dial USSD bar (replaces bulky extra button)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0x331E293B) else Color.White.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, brandColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDial() }
                    .testTag("${testTagPrefix}_ussd_box")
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
                                imageVector = Icons.Filled.Call,
                                contentDescription = null,
                                tint = brandColor,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Code USSD (cliquer pour composer) :",
                                fontSize = 9.sp,
                                color = if (isDark) DarkTextTertiary else LightTextTertiary
                            )
                            Text(
                                text = ussdCode,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = brandColor
                            )
                        }
                    }

                    IconButton(
                        onClick = onCopyUssd,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("${testTagPrefix}_btn_copy_ussd")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copier le code USSD",
                            tint = if (isDark) DarkTextSecondary else LightTextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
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
            // Header Row: Operator, Transfer direct badge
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
                    modifier = Modifier.weight(1f)
                )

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

            // Direct Click-to-copy Number Bar (compact and elegant)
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
                        Column {
                            Text(
                                text = "Numéro (toucher pour copier) :",
                                fontSize = 9.sp,
                                color = if (isDark) DarkTextTertiary else LightTextTertiary
                            )
                            Text(
                                text = transferNumber,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                color = brandColor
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

package com.officialdev.queueease.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.officialdev.queueease.R

/*
 * Theme.kt - QueueEase's look: colours and letters.
 *
 * The palette is warm on purpose (think late afternoon in a busy banking hall,
 * not a cold hospital): sand paper, deep ink, coral for "do this", mango for
 * "look here", leaf green for "done".
 *
 * Two typefaces:
 *   DM Serif Display - big, friendly headings and the ticket numbers
 *   Poppins          - everything else, easy to read on small phones
 */
object Qe {
    val Sand = Color(0xFFFBF3E8)      // page background
    val Paper = Color(0xFFFFFDF8)     // cards
    val Ink = Color(0xFF221D3B)       // main text
    val InkSoft = Color(0xFF615B78)   // quieter text
    val Line = Color(0xFFEADFCF)      // thin borders
    val Coral = Color(0xFFE4613F)     // main buttons, "your turn"
    val CoralDeep = Color(0xFFB9472A)
    val CoralTint = Color(0xFFFCE3D9)
    val Mango = Color(0xFFF4B43C)     // highlights, display numbers
    val MangoTint = Color(0xFFFDF0D2)
    val Leaf = Color(0xFF2E8B6A)      // served / connected
    val LeafTint = Color(0xFFDDF1E8)
    val Night = Color(0xFF17132B)     // display screen background
    val NightCard = Color(0xFF241E40)
}

val Serif = FontFamily(Font(R.font.dm_serif_display, FontWeight.Normal))
val Sans = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

private val QeTypography = Typography(
    displayLarge = TextStyle(fontFamily = Serif, fontSize = 64.sp, lineHeight = 68.sp, color = Qe.Ink),
    headlineLarge = TextStyle(fontFamily = Serif, fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = Serif, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = Serif, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun QueueEaseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Qe.Coral, onPrimary = Color.White,
            secondary = Qe.Mango, onSecondary = Qe.Ink,
            background = Qe.Sand, onBackground = Qe.Ink,
            surface = Qe.Paper, onSurface = Qe.Ink,
            surfaceVariant = Qe.Sand, onSurfaceVariant = Qe.InkSoft,
            outline = Qe.Line, error = Qe.CoralDeep,
        ),
        typography = QeTypography,
        content = content,
    )
}

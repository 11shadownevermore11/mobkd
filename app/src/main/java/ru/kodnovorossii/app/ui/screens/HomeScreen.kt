package ru.kodnovorossii.app.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import ru.kodnovorossii.app.AppViewModel
import ru.kodnovorossii.app.R
import ru.kodnovorossii.app.ui.components.photoGrade
import ru.kodnovorossii.app.ui.theme.LocalVisual

private val WordmarkFont = FontFamily(Font(R.font.cormorant_bold))
private val HeadlineFont = FontFamily(Font(R.font.cormorant_italic))

@Composable
fun GuideWordmark(color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text("Путеводитель", fontFamily = HeadlineFont, fontSize = 21.sp, color = color)
        Spacer(Modifier.height(3.dp))
        Text("КОД НОВОРОССИИ", fontFamily = WordmarkFont, color = color,
            fontSize = 28.sp, lineHeight = 31.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.width(58.dp).height(3.dp).clip(CircleShape).background(color.copy(alpha = .55f)))
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val visual = LocalVisual.current
    val palette = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(visual.sky)) {
        // Proportions of the selected reference, independently of screen density.
        val w = maxWidth
        val h = maxHeight
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val short = h < 480.dp || fontScale > 1.25f
        val headlineSize = (w.value * .137f).coerceIn(40f, 57f).sp
        Image(painterResource(R.drawable.hero_terrikons), null,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(h * .78f),
            contentScale = ContentScale.Crop, alignment = Alignment.Center, colorFilter = photoGrade(.10f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to visual.sky, .37f to visual.sky, .49f to visual.sky.copy(alpha = .70f),
            .57f to visual.sky.copy(alpha = .05f), .79f to Color.Transparent, 1f to palette.background
        )))
        if (short) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = h)
                .padding(horizontal = 24.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                GuideWordmark(visual.ink, Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))
                Text("Откройте\nновые регионы\nРоссии", fontFamily = HeadlineFont, color = visual.ink,
                    fontSize = 38.sp, lineHeight = 39.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Места, события и маршруты", color = visual.ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(115.dp))
                StartJourney(nav, Modifier.fillMaxWidth().height(54.dp))
            }
        } else {
            // Brand at the upper-left, headline centered in the upper half, CTA over the lower forest.
            GuideWordmark(visual.ink, Modifier.align(Alignment.TopStart).padding(start = w * .15f, end = 16.dp, top = h * .085f))
            Column(Modifier.align(Alignment.TopCenter).padding(top = h * .235f).fillMaxWidth(.90f),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Откройте\nновые регионы\nРоссии", fontFamily = HeadlineFont, color = visual.ink,
                    textAlign = TextAlign.Center, fontSize = headlineSize, lineHeight = headlineSize * .95f,
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("Места, события и маршруты", color = visual.ink, style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center)
            }
            StartJourney(nav, Modifier.align(Alignment.BottomCenter).padding(bottom = h * .035f).fillMaxWidth(.84f).height(56.dp))
        }
    }
}

@Composable
private fun StartJourney(nav: NavController, modifier: Modifier) {
    val palette = MaterialTheme.colorScheme
    Button(onClick = { nav.navigate("catalog") { launchSingleTop = true } }, modifier = modifier,
        shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)) {
        Text("Начать путешествие", fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
    }
}

/** Анимация заставки зависит только от локальной инициализации; сеть не блокирует вход. */
@Composable
fun GuideLoading() {
    val visual = LocalVisual.current
    val palette = MaterialTheme.colorScheme
    val activity = LocalContext.current as? ComponentActivity
    val dark = ru.kodnovorossii.app.ui.theme.LocalDark.current
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark || visual.mixed
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val transition = rememberInfiniteTransition(label = "mist")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mist")
    Box(Modifier.fillMaxSize().background(visual.sky)) {
        Image(painterResource(R.drawable.hero_terrikons), null,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1.03f + .035f * phase; scaleY = scaleX },
            contentScale = ContentScale.Crop, colorFilter = photoGrade(.12f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to visual.sky, .44f to visual.sky.copy(alpha = .91f), .70f to Color.Transparent, 1f to palette.background
        )))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 110.dp, start = 32.dp, end = 32.dp)
            .graphicsLayer { alpha = .78f + .22f * phase }, horizontalAlignment = Alignment.CenterHorizontally) {
            GuideWordmark(visual.ink)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            LinearProgressIndicator(modifier = Modifier.width(110.dp).height(3.dp).clip(CircleShape),
                color = palette.primary, trackColor = palette.primary.copy(alpha = .25f))
            Spacer(Modifier.height(14.dp))
            Text("Открываем путеводитель", color = palette.onBackground, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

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
        Text("ПУТЕВОДИТЕЛЬ", fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Medium, color = color)
        Spacer(Modifier.height(3.dp))
        Text("КОД НОВОРОССИИ", fontFamily = WordmarkFont, color = color,
            fontSize = 28.sp, lineHeight = 30.sp)
        Spacer(Modifier.height(10.dp))
        Box(Modifier.width(58.dp).height(3.dp).clip(CircleShape).background(color.copy(alpha = .55f)))
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, nav: NavController) {
    val visual = LocalVisual.current
    val palette = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(visual.sky)) {
        val compact = maxHeight < 600.dp
        val sceneHeight = maxHeight
        val headlineSize = if (maxWidth < 350.dp) 44.sp else 52.sp
        Image(painterResource(R.drawable.hero_terrikons), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.Center, colorFilter = photoGrade(0.15f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to visual.sky, .37f to visual.sky.copy(alpha = .98f), .59f to visual.sky.copy(alpha = .05f),
            .77f to palette.background.copy(alpha = .04f), 1f to palette.background
        )))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = sceneHeight)
            .padding(start = 26.dp, end = 26.dp, top = if (compact) 22.dp else 36.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            GuideWordmark(visual.ink, Modifier.fillMaxWidth())
            Spacer(Modifier.height(if (compact) 22.dp else 40.dp))
            Text("Откройте\nновые регионы\nРоссии", fontFamily = HeadlineFont, color = visual.ink,
                textAlign = TextAlign.Center, fontSize = headlineSize, lineHeight = headlineSize * .94f,
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Text("Места, события и маршруты", color = visual.ink, style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f, fill = true).heightIn(min = 128.dp))
            Button(onClick = { nav.navigate("catalog") }, modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = palette.onPrimary)) {
                Text("Начать путешествие", fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
            }
        }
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

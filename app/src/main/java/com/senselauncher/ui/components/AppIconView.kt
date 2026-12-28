package com.senselauncher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.senselauncher.data.apps.AppInfo
import com.senselauncher.ui.theme.SkyAccent

private val IconShape = RoundedCornerShape(16.dp)
private val PlaceholderBg = Color(0x331E293B)
private val BadgeBg = Color(0xFF0F172A)
private val BadgeBorder = Color(0x55FFFFFF)

@Composable
fun AppIconView(
    app: AppInfo,
    size: Dp = 54.dp,
    modifier: Modifier = Modifier
) {
    AppIconView(
        bitmap = app.icon,
        contentDescription = app.label,
        fallbackLabel = app.label,
        size = size,
        modifier = modifier
    )
}

@Composable
fun AppIconView(
    bitmap: ImageBitmap?,
    contentDescription: String,
    fallbackLabel: String,
    size: Dp = 54.dp,
    badgeBitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.size(size)) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(IconShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(IconShape)
                    .background(PlaceholderBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = fallbackLabel.take(1).uppercase(),
                    color = SkyAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.37f).sp
                )
            }
        }

        if (badgeBitmap != null) {
            Image(
                bitmap = badgeBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.38f)
                    .clip(CircleShape)
                    .background(BadgeBg)
                    .border(1.dp, BadgeBorder, CircleShape)
            )
        }
    }
}

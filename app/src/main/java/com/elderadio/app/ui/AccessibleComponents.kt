package com.elderadio.app.ui

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File

/**
 * Debounces taps by [debounceMs] so hand tremors don't trigger accidental double-taps.
 */
@Composable
fun rememberDebouncedClick(
    debounceMs: Long = 500L,
    onClick: () -> Unit
): () -> Unit {
    val lastClickRef = remember { longArrayOf(0L) }
    return {
        val now = SystemClock.elapsedRealtime()
        if (now - lastClickRef[0] >= debounceMs) {
            lastClickRef[0] = now
            onClick()
        }
    }
}

@Composable
fun BigSolidButton(
    text: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color = Color.White,
    height: Dp = 78.dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val safeClick = rememberDebouncedClick(onClick = onClick)
    Button(
        onClick = safeClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(32.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BigOutlinedButton(
    text: String,
    icon: ImageVector,
    borderColor: Color = EldeColors.Navy,
    contentColor: Color = EldeColors.Navy,
    height: Dp = 76.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val safeClick = rememberDebouncedClick(onClick = onClick)
    OutlinedButton(
        onClick = safeClick,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(2.5.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.White,
            contentColor = contentColor
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun BookCoverArt(
    coverImagePath: String?,
    title: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val file = remember(coverImagePath) {
        coverImagePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(EldeColors.NavyLight),
        contentAlignment = Alignment.Center
    ) {
        if (file != null) {
            AsyncImage(
                model = file,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.AutoStories,
                contentDescription = title,
                tint = EldeColors.Navy,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

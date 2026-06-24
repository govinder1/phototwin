package com.govi.phototwin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.govi.phototwin.ui.theme.Primary
import com.govi.phototwin.ui.theme.SecondaryContainer
import com.govi.phototwin.ui.theme.Error

@Composable
fun PhotoTwinLogo(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.aspectRatio(1f)) {
        val size = maxWidth
        
        // Back Photo Frame (Yellow/Secondary)
        Box(
            modifier = Modifier
                .size(size * 0.45f)
                .offset(x = size * 0.25f, y = size * 0.25f)
                .border(
                    width = (size * 0.06f),
                    color = SecondaryContainer.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(size * 0.04f)
                )
        )

        // Front Photo Frame (Blue/Primary)
        Box(
            modifier = Modifier
                .size(size * 0.45f)
                .offset(x = size * 0.35f, y = size * 0.35f)
                .background(Color.White, RoundedCornerShape(size * 0.04f))
                .border(
                    width = (size * 0.06f),
                    color = Primary,
                    shape = RoundedCornerShape(size * 0.04f)
                )
        )

        // Geometric Element (Red/Error Circle)
        Box(
            modifier = Modifier
                .size(size * 0.18f)
                .offset(x = size * 0.62f, y = size * 0.27f)
                .background(Error, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.1f)
            )
        }
    }
}

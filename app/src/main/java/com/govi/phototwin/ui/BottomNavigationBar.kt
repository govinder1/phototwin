package com.govi.phototwin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.govi.phototwin.ui.theme.*

@Composable
fun BottomNavigationBar(
    currentScreen: String,
    enabled: Boolean = true,
    onHomeClick: () -> Unit = {},
    onDuplicatesClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {}
) {
    Surface(
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp), // Height adjusted for equal margins and spacing
        shadowElevation = 16.dp
    ) {
        Column {
            // Top border line for separation
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.05f)))
            
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically // Symmetrical vertical alignment
            ) {
                NavItem(
                    isSelected = currentScreen == "home",
                    label = "Home",
                    icon = Icons.Default.Home,
                    enabled = enabled,
                    onClick = onHomeClick,
                    modifier = Modifier.weight(1f) // Evenly spaced
                )

                NavItem(
                    isSelected = currentScreen == "duplicates",
                    label = "Duplicates",
                    icon = Icons.Default.ContentCopy,
                    enabled = enabled,
                    onClick = onDuplicatesClick,
                    modifier = Modifier.weight(1f) // Evenly spaced
                )
                
                NavItem(
                    isSelected = currentScreen == "settings",
                    label = "Settings",
                    icon = Icons.Default.Settings,
                    enabled = enabled,
                    onClick = onSettingsClick,
                    modifier = Modifier.weight(1f) // Evenly spaced
                )
            }
        }
    }
}

@Composable
private fun NavItem(
    isSelected: Boolean,
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    
    val contentColor = if (isSelected) Primary else OnSurfaceVariant
    val alpha = if (enabled) 1f else 0.4f

    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center // Symmetrical vertical centering
    ) {
        Box(
            modifier = Modifier
                .height(32.dp)
                .width(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isSelected) Primary.copy(alpha = 0.1f * alpha) else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor.copy(alpha = alpha),
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor.copy(alpha = alpha),
                lineHeight = 16.sp
            )
        )
    }
}

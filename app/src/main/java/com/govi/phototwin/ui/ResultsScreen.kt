package com.govi.phototwin.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.govi.phototwin.ui.theme.BauhausBlue
import com.govi.phototwin.ui.theme.BauhausRed
import com.govi.phototwin.ui.theme.BauhausYellow
import com.govi.phototwin.ui.theme.Primary
import kotlin.math.ceil

// Custom modifier for Bauhaus shadow
fun Modifier.bauhausShadow(color: Color = Color.Black, offset: Dp = 4.dp) = this.drawBehind {
    if (color != Color.Transparent) {
        drawRect(
            color = color,
            topLeft = Offset(offset.toPx(), offset.toPx()),
            size = size
        )
    }
}

data class DuplicateItem(
    val id: String,
    val name: String,
    val size: Double, // Size in MB
    val date: String,
    var isSelected: Boolean = false
)

data class DuplicateGroup(
    val title: String,
    val items: List<DuplicateItem>,
    val color: Color,
    val type: DuplicateType
)

enum class DuplicateType {
    EXACT, SIMILAR
}

sealed class ResultsListItem {
    data class Header(val title: String, val color: Color) : ResultsListItem()
    data class PhotoEntry(val groupTitle: String, val item: DuplicateItem) : ResultsListItem()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    onBackClick: () -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val context = LocalContext.current
    var filterType by remember { mutableStateOf<DuplicateType?>(null) } 
    val listState = rememberLazyListState()

    // Groups state
    val groups = remember {
        mutableStateListOf<DuplicateGroup>().apply {
            // Generate some dummy groups if list is empty for testing pagination
            repeat(25) { i ->
                add(
                    DuplicateGroup(
                        title = if (i % 2 == 0) "Exact Matches ${i + 1}" else "Similar Content ${i + 1}",
                        color = if (i % 2 == 0) BauhausBlue else BauhausYellow,
                        type = if (i % 2 == 0) DuplicateType.EXACT else DuplicateType.SIMILAR,
                        items = listOf(
                            DuplicateItem("${i}_1", "IMG_2023_${i}_1.JPG", 4.2, "Oct 24, 2023", i == 0),
                            DuplicateItem("${i}_2", "IMG_2023_${i}_2.JPG", 4.2, "Oct 24, 2023", false)
                        )
                    )
                )
            }
        }
    }

    val filteredGroups = if (filterType == null) groups else groups.filter { it.type == filterType }

    // FORCE MB DISPLAY: Always show potential savings in MB
    val totalPotentialSavingsMb = remember(groups.size) {
        groups.sumOf { group -> 
            if (group.items.size > 1) group.items.drop(1).sumOf { it.size } else 0.0
        }
    }
    val savingsFormatted = String.format("%.1f MB", totalPotentialSavingsMb)

    // PAGINATION LOGIC: 10 groups per page
    val groupsPerPage = 10
    var currentPage by remember { mutableStateOf(1) }
    
    val totalPages = ceil(filteredGroups.size.toDouble() / groupsPerPage).toInt().coerceAtLeast(1)
    if (currentPage > totalPages) currentPage = totalPages

    // Scroll to top when page changes
    LaunchedEffect(currentPage) {
        listState.animateScrollToItem(0)
    }

    // Generate list items for the current page
    val pagedListItems = remember(filteredGroups, currentPage) {
        val start = (currentPage - 1) * groupsPerPage
        val end = (start + groupsPerPage).coerceAtMost(filteredGroups.size)
        val currentGroupsPage = if (start < filteredGroups.size) filteredGroups.subList(start, end) else emptyList()
        
        val listWithHeaders = mutableListOf<ResultsListItem>()
        currentGroupsPage.forEach { group ->
            listWithHeaders.add(ResultsListItem.Header(group.title, group.color))
            group.items.forEach { item ->
                listWithHeaders.add(ResultsListItem.PhotoEntry(group.title, item))
            }
        }
        listWithHeaders
    }

    val selectedItems = groups.flatMap { it.items }.filter { it.isSelected }
    val selectedCount = selectedItems.size
    val selectedSizeTotal = selectedItems.sumOf { it.size }
    val selectedSizeFormatted = String.format("%.1f MB", selectedSizeTotal)

    Scaffold(
        topBar = {
            Surface(shadowElevation = 4.dp) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            "SCAN RESULTS",
                            style = TextStyle(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Primary
                            )
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Primary)
                        }
                    },
                    actions = {
                        IconButton(onClick = { 
                            filterType = when (filterType) {
                                null -> DuplicateType.EXACT
                                DuplicateType.EXACT -> DuplicateType.SIMILAR
                                DuplicateType.SIMILAR -> null
                            }
                        }) { 
                            Icon(
                                imageVector = if (filterType == null) Icons.Default.FilterList else Icons.Default.FilterListOff, 
                                contentDescription = "Filter",
                                tint = Primary
                            ) 
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.White
                    ),
                    windowInsets = WindowInsets.statusBars
                )
            }
        },
        bottomBar = {
            ResultsBottomBar(
                selectedCount = selectedCount,
                selectedSize = selectedSizeFormatted,
                onKeepAll = {
                    groups.indices.forEach { i ->
                        groups[i] = groups[i].copy(items = groups[i].items.map { it.copy(isSelected = false) })
                    }
                },
                onDeleteSelected = {
                    if (selectedCount > 0) {
                        // Simulate deletion logic
                        groups.indices.forEach { i ->
                            groups[i] = groups[i].copy(items = groups[i].items.filter { !it.isSelected })
                        }
                        Toast.makeText(context, "Successfully deleted selected items", Toast.LENGTH_SHORT).show()
                    }
                },
                onHomeClick = onNavigateToHome,
                onDuplicatesClick = { /* Already here */ },
                onSettingsClick = onNavigateToSettings
            )
        }
    ) { innerPadding ->
        if (groups.all { it.items.isEmpty() }) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("No Data Available.", style = MaterialTheme.typography.headlineSmall, color = Color.Gray)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                item {
                    SavingsSummary(savingsFormatted)
                }

                items(pagedListItems) { listItem ->
                    when (listItem) {
                        is ResultsListItem.Header -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(listItem.color.copy(alpha = 0.1f))
                                    .border(width = 1.dp, color = Color.Black)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = listItem.title.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.5.sp
                                )
                            }
                        }
                        is ResultsListItem.PhotoEntry -> {
                            DuplicateItemRow(
                                item = listItem.item,
                                onToggle = {
                                    val gIdx = groups.indexOfFirst { it.title == listItem.groupTitle }
                                    if (gIdx != -1) {
                                        val updatedItems = groups[gIdx].items.toMutableList()
                                        val iIdx = updatedItems.indexOfFirst { it.id == listItem.item.id }
                                        if (iIdx != -1) {
                                            updatedItems[iIdx] = updatedItems[iIdx].copy(isSelected = !updatedItems[iIdx].isSelected)
                                            groups[gIdx] = groups[gIdx].copy(items = updatedItems)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                if (totalPages > 1) {
                    item {
                        PaginationSection(
                            currentPage = currentPage,
                            totalPages = totalPages,
                            onPrev = { if (currentPage > 1) currentPage-- },
                            onNext = { if (currentPage < totalPages) currentPage++ }
                        )
                    }
                }
                
                item {
                    Spacer(modifier = Modifier.height(180.dp))
                }
            }
        }
    }
}

@Composable
fun PaginationSection(
    currentPage: Int,
    totalPages: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Bauhaus style button: PREV
        OutlinedButton(
            onClick = onPrev,
            enabled = currentPage > 1,
            shape = RoundedCornerShape(0.dp),
            border = BorderStroke(2.dp, Color.Black),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = Color.Black,
                disabledContentColor = Color.Gray
            ),
            modifier = Modifier.width(110.dp).height(48.dp)
        ) {
            Text("PREV", fontWeight = FontWeight.Black, fontSize = 14.sp)
        }

        Text(
            text = "$currentPage / $totalPages",
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        // Bauhaus style button: NEXT
        Button(
            onClick = onNext,
            enabled = currentPage < totalPages,
            shape = RoundedCornerShape(0.dp),
            border = BorderStroke(2.dp, Color.Black),
            colors = ButtonDefaults.buttonColors(
                containerColor = BauhausBlue,
                contentColor = Color.White,
                disabledContainerColor = BauhausBlue.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .width(110.dp)
                .height(48.dp)
                .bauhausShadow(
                    color = if (currentPage < totalPages) Color.Black else Color.Transparent,
                    offset = 4.dp
                )
        ) {
            Text(
                "NEXT", 
                fontWeight = FontWeight.Black, 
                fontSize = 14.sp
            )
        }
    }
}

@Composable
fun SavingsSummary(savings: String) {
    Box(modifier = Modifier.padding(16.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow()
                .background(Color.White)
                .border(2.dp, Color.Black)
                .padding(24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "POTENTIAL SAVINGS",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                        letterSpacing = 2.sp
                    )
                    Text(
                        savings,
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        color = BauhausBlue
                    )
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .border(2.dp, Color.Black)
                        .background(BauhausYellow.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.CloudDone,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = Color.Black
                    )
                }
            }
        }
    }
}

@Composable
fun DuplicateItemRow(item: DuplicateItem, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .border(2.dp, Color.Black)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Icon(
                Icons.Default.Image,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center),
                tint = Color.Black.copy(alpha = 0.2f)
            )
        }
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = "${item.size} MB • ${item.date}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        
        Checkbox(
            checked = item.isSelected,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(checkedColor = BauhausBlue)
        )
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), thickness = 1.dp, color = Color.Black.copy(alpha = 0.1f))
}

@Composable
fun ResultsBottomBar(
    selectedCount: Int, 
    selectedSize: String,
    onKeepAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onHomeClick: () -> Unit,
    onDuplicatesClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Selection Counter Overlay
        if (selectedCount > 0) {
            Box(
                modifier = Modifier
                    .offset(y = (-100).dp)
                    .zIndex(1f)
                    .bauhausShadow(offset = 4.dp)
                    .background(Color.Black)
                    .border(2.dp, Color.Black)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "$selectedCount ITEMS SELECTED ($selectedSize)",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.Black.copy(alpha = 0.05f)),
            color = Color.White,
            shadowElevation = 16.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OutlinedButton(
                        onClick = onKeepAll,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp),
                        shape = RoundedCornerShape(0.dp),
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.Black)
                    ) {
                        Text("KEEP ALL", fontWeight = FontWeight.Black, color = Color.Black)
                    }
                    
                    Button(
                        onClick = onDeleteSelected,
                        modifier = Modifier
                            .weight(2f)
                            .height(52.dp)
                            .bauhausShadow(),
                        shape = RoundedCornerShape(0.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BauhausRed),
                        border = androidx.compose.foundation.BorderStroke(2.dp, Color.Black)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("DELETE SELECTED", fontWeight = FontWeight.Black)
                    }
                }
                
                BottomNavigationBar(
                    currentScreen = "duplicates",
                    onHomeClick = onHomeClick,
                    onDuplicatesClick = onDuplicatesClick,
                    onSettingsClick = onSettingsClick
                )
            }
        }
    }
}

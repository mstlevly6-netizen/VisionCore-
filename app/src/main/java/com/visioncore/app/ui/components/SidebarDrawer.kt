package com.visioncore.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.visioncore.app.data.model.ChatSession
import com.visioncore.app.data.model.SidebarDestination

@Composable
fun SidebarDrawerContent(
    activeDestination: SidebarDestination,
    activeSessionId: String,
    chatHistory: List<ChatSession>,
    onSelectDestination: (SidebarDestination) -> Unit,
    onSelectChatSession: (ChatSession) -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier.width(300.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerContentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                BlueEyeLogo(size = 28.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Vision Core",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(10.dp))

            SidebarNavItem(
                label = SidebarDestination.NEW_CHAT.label,
                icon = Icons.Outlined.AddComment,
                selected = activeDestination == SidebarDestination.NEW_CHAT,
                onClick = { onSelectDestination(SidebarDestination.NEW_CHAT) }
            )
            SidebarNavItem(
                label = SidebarDestination.SEARCH_CHATS.label,
                icon = Icons.Outlined.Search,
                selected = activeDestination == SidebarDestination.SEARCH_CHATS,
                onClick = { onSelectDestination(SidebarDestination.SEARCH_CHATS) }
            )
            SidebarNavItem(
                label = SidebarDestination.IMAGES.label,
                icon = Icons.Outlined.Image,
                selected = activeDestination == SidebarDestination.IMAGES,
                onClick = { onSelectDestination(SidebarDestination.IMAGES) }
            )
            SidebarNavItem(
                label = SidebarDestination.LIBRARY.label,
                icon = Icons.Outlined.CollectionsBookmark,
                selected = activeDestination == SidebarDestination.LIBRARY,
                onClick = { onSelectDestination(SidebarDestination.LIBRARY) }
            )
            SidebarNavItem(
                label = SidebarDestination.PROJECTS.label,
                icon = Icons.Outlined.Folder,
                selected = activeDestination == SidebarDestination.PROJECTS,
                onClick = { onSelectDestination(SidebarDestination.PROJECTS) }
            )
            SidebarNavItem(
                label = SidebarDestination.EXPLORE.label,
                icon = Icons.Outlined.Explore,
                selected = activeDestination == SidebarDestination.EXPLORE,
                onClick = { onSelectDestination(SidebarDestination.EXPLORE) }
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(10.dp))

            Text(
                text = "Chat history",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (chatHistory.isEmpty()) {
                    item {
                        Text(
                            text = "No recent chats yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                } else {
                    items(chatHistory, key = { it.id }) { session ->
                        val selected = session.id == activeSessionId &&
                            activeDestination == SidebarDestination.NEW_CHAT
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectChatSession(session) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = session.title.ifBlank { "New Chat" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(6.dp))

            SidebarNavItem(
                label = SidebarDestination.SETTINGS.label,
                icon = Icons.Outlined.Settings,
                selected = activeDestination == SidebarDestination.SETTINGS,
                onClick = { onSelectDestination(SidebarDestination.SETTINGS) }
            )
        }
    }
}

@Composable
private fun SidebarNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        icon = { Icon(icon, contentDescription = label) },
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unselectedContainerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

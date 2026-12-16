package com.lumina.gallery

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString

@Composable
internal fun RowScope.PhotosNavigationItem(selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(Modifier.weight(1f)) {
        // Keep Material's indicator and ripple, with a single gesture and semantics target above them.
        Row(Modifier.fillMaxWidth()) {
            NavigationBarItem(
                selected = selected,
                onClick = {},
                icon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                label = { Text("Photos") },
                modifier = Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {},
                interactionSource = interactions
            )
        }
        Box(
            Modifier.matchParentSize()
                .combinedClickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = "Open private vault"
                )
                .semantics {
                    this.selected = selected
                    text = AnnotatedString("Photos")
                }
        )
    }
}

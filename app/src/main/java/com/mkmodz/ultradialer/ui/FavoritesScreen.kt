package com.mkmodz.ultradialer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mkmodz.ultradialer.data.Store

@Composable
fun FavoritesScreen(state: AppState, onOpen: (Long) -> Unit) {
    val call = rememberCallStarter()
    val favs by Store.favorites.collectAsState()
    val list = state.contacts.filter { favs.contains(it.id.toString()) }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Favorites", "${list.size} CONTACTS")
        if (!state.contactsOk) {
            Text(
                "Allow contacts access in the Contacts tab to see your favorites.",
                Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (list.isEmpty()) {
            Text(
                "No favorites yet. Open a contact and tap the star to add one.",
                Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyVerticalGrid(
            GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(list, key = { it.id }) { c ->
                Appear {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .glass()
                            .clickable { call(c.numbers.first()) }
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Avatar(c.name, c.photoBig ?: c.photo, 88.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(c.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Call, "Call", tint = CallGreen, modifier = Modifier.size(18.dp))
                            NumberMenu(c.numbers.first(), c, call, onDetails = { onOpen(c.id) })
                        }
                    }
                }
            }
        }
    }
}

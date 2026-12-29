package com.bykyo.sparknote

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** The SparkNote title. It opens the side menu. */
@Composable
internal fun BrandButton(modifier: Modifier, open: () -> Unit) {
    Box(modifier) {
        BoxWithConstraints(
            Modifier.clip(CircleShape)
                .clickable(onClickLabel = tx("Menüyü aç", "Open menu"), role = Role.Button, onClick = open)
                .heightIn(min = 48.dp).padding(end = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Brand(size = if (maxWidth < 168.dp) 18.sp else 23.sp)
        }
    }
}

@Composable
internal fun Library.SideMenu(drawer: DrawerState, openNearby: () -> Unit, openAgenda: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    ModalDrawerSheet(Modifier.widthIn(max = 340.dp), drawerContainerColor = CardBg, drawerContentColor = Paper) {
        Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Brand(Modifier.weight(1f))
                Action(Icons.Rounded.Close, t("Menüyü kapat", "Close menu")) { scope.launch { drawer.close() } }
            }
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).clickable {
                    scope.launch { drawer.close(); openAgenda() }
                }.heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.CalendarMonth, null, tint = Gold)
                Text(t("Ajanda", "Agenda"), Modifier.padding(start = 12.dp))
            }
            DriveSettings()
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).clickable {
                    scope.launch { drawer.close(); openNearby() }
                }.heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.WifiTethering, null, tint = Gold)
                Text(t("Yakındaki Cihazlar", "Nearby Devices"), Modifier.padding(start = 12.dp))
            }
        }
    }
}

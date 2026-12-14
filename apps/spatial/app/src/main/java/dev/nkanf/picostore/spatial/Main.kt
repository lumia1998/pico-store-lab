package dev.nkanf.picostore.spatial

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import dev.nkanf.picostore.spatial.content.HomePage

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowConstraints(
                            minWidth = 860.dp,
                            minHeight = 560.dp,
                            maxWidth = 1480.dp,
                            maxHeight = 960.dp,
                        ),
                ) {
                    HomePage()
                }
            }
        }
    }

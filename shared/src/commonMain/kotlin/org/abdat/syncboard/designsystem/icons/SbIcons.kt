package org.abdat.syncboard.designsystem.icons

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.ic_add
import syncboard.shared.generated.resources.ic_app_tile
import syncboard.shared.generated.resources.ic_backspace
import syncboard.shared.generated.resources.ic_theme_auto
import syncboard.shared.generated.resources.ic_sun
import syncboard.shared.generated.resources.ic_camera
import syncboard.shared.generated.resources.ic_frame
import syncboard.shared.generated.resources.ic_laser
import syncboard.shared.generated.resources.ic_front
import syncboard.shared.generated.resources.ic_sparkle
import syncboard.shared.generated.resources.ic_moon
import syncboard.shared.generated.resources.ic_bolt
import syncboard.shared.generated.resources.ic_arrow
import syncboard.shared.generated.resources.ic_back
import syncboard.shared.generated.resources.ic_broadcast
import syncboard.shared.generated.resources.ic_check
import syncboard.shared.generated.resources.ic_circle
import syncboard.shared.generated.resources.ic_close
import syncboard.shared.generated.resources.ic_copy
import syncboard.shared.generated.resources.ic_cube
import syncboard.shared.generated.resources.ic_delete
import syncboard.shared.generated.resources.ic_diamond
import syncboard.shared.generated.resources.ic_drag
import syncboard.shared.generated.resources.ic_eraser
import syncboard.shared.generated.resources.ic_expand_more
import syncboard.shared.generated.resources.ic_fit
import syncboard.shared.generated.resources.ic_folder
import syncboard.shared.generated.resources.ic_formula
import syncboard.shared.generated.resources.ic_graph
import syncboard.shared.generated.resources.ic_grid
import syncboard.shared.generated.resources.ic_hand
import syncboard.shared.generated.resources.ic_highlighter
import syncboard.shared.generated.resources.ic_home
import syncboard.shared.generated.resources.ic_image
import syncboard.shared.generated.resources.ic_info
import syncboard.shared.generated.resources.ic_keyboard
import syncboard.shared.generated.resources.ic_line
import syncboard.shared.generated.resources.ic_line_weight
import syncboard.shared.generated.resources.ic_link
import syncboard.shared.generated.resources.ic_lock
import syncboard.shared.generated.resources.ic_logout
import syncboard.shared.generated.resources.ic_monitor
import syncboard.shared.generated.resources.ic_more
import syncboard.shared.generated.resources.ic_music_note
import syncboard.shared.generated.resources.ic_palette
import syncboard.shared.generated.resources.ic_pen
import syncboard.shared.generated.resources.ic_phone
import syncboard.shared.generated.resources.ic_play
import syncboard.shared.generated.resources.ic_qr
import syncboard.shared.generated.resources.ic_redo
import syncboard.shared.generated.resources.ic_refresh
import syncboard.shared.generated.resources.ic_remove
import syncboard.shared.generated.resources.ic_search
import syncboard.shared.generated.resources.ic_select
import syncboard.shared.generated.resources.ic_settings
import syncboard.shared.generated.resources.ic_shapes
import syncboard.shared.generated.resources.ic_share
import syncboard.shared.generated.resources.ic_square
import syncboard.shared.generated.resources.ic_text
import syncboard.shared.generated.resources.ic_triangle
import syncboard.shared.generated.resources.ic_undo
import syncboard.shared.generated.resources.ic_user_add
import syncboard.shared.generated.resources.ic_users
import syncboard.shared.generated.resources.ic_visibility
import syncboard.shared.generated.resources.ic_warning
import syncboard.shared.generated.resources.ic_wifi
import syncboard.shared.generated.resources.ic_wifi_off

/** Material Symbols Rounded (weight 400), bundled as vector XML. Names match `design/screens/icons.js`. */
object SbIcons {
    val Add: DrawableResource get() = Res.drawable.ic_add

    /** The C2 app tile (multicolour, never tinted): Home header mark and desktop window icon (app-branding spec). */
    val AppTile: DrawableResource get() = Res.drawable.ic_app_tile

    val Arrow: DrawableResource get() = Res.drawable.ic_arrow
    val Back: DrawableResource get() = Res.drawable.ic_back
    val Broadcast: DrawableResource get() = Res.drawable.ic_broadcast
    val Camera: DrawableResource get() = Res.drawable.ic_camera
    val Frame: DrawableResource get() = Res.drawable.ic_frame
    val Laser: DrawableResource get() = Res.drawable.ic_laser
    val Front: DrawableResource get() = Res.drawable.ic_front
    val Check: DrawableResource get() = Res.drawable.ic_check
    val Circle: DrawableResource get() = Res.drawable.ic_circle
    val Close: DrawableResource get() = Res.drawable.ic_close
    val Copy: DrawableResource get() = Res.drawable.ic_copy
    val Cube: DrawableResource get() = Res.drawable.ic_cube
    val Delete: DrawableResource get() = Res.drawable.ic_delete
    val Drag: DrawableResource get() = Res.drawable.ic_drag
    val Diamond: DrawableResource get() = Res.drawable.ic_diamond
    val Eraser: DrawableResource get() = Res.drawable.ic_eraser
    val ExpandMore: DrawableResource get() = Res.drawable.ic_expand_more
    val Fit: DrawableResource get() = Res.drawable.ic_fit
    val Folder: DrawableResource get() = Res.drawable.ic_folder
    val Formula: DrawableResource get() = Res.drawable.ic_formula
    val Graph: DrawableResource get() = Res.drawable.ic_graph
    val Grid: DrawableResource get() = Res.drawable.ic_grid
    val Hand: DrawableResource get() = Res.drawable.ic_hand
    val Highlighter: DrawableResource get() = Res.drawable.ic_highlighter
    val Home: DrawableResource get() = Res.drawable.ic_home
    val Image: DrawableResource get() = Res.drawable.ic_image
    val Info: DrawableResource get() = Res.drawable.ic_info
    val Keyboard: DrawableResource get() = Res.drawable.ic_keyboard
    val Line: DrawableResource get() = Res.drawable.ic_line
    val LineWeight: DrawableResource get() = Res.drawable.ic_line_weight
    val Link: DrawableResource get() = Res.drawable.ic_link
    val Lock: DrawableResource get() = Res.drawable.ic_lock
    val Logout: DrawableResource get() = Res.drawable.ic_logout
    val Monitor: DrawableResource get() = Res.drawable.ic_monitor
    val More: DrawableResource get() = Res.drawable.ic_more
    val MusicNote: DrawableResource get() = Res.drawable.ic_music_note
    val Palette: DrawableResource get() = Res.drawable.ic_palette
    val Pen: DrawableResource get() = Res.drawable.ic_pen
    val Phone: DrawableResource get() = Res.drawable.ic_phone
    val Play: DrawableResource get() = Res.drawable.ic_play
    val Qr: DrawableResource get() = Res.drawable.ic_qr
    val Redo: DrawableResource get() = Res.drawable.ic_redo
    val Refresh: DrawableResource get() = Res.drawable.ic_refresh
    val Remove: DrawableResource get() = Res.drawable.ic_remove
    val Search: DrawableResource get() = Res.drawable.ic_search
    val Select: DrawableResource get() = Res.drawable.ic_select
    val Settings: DrawableResource get() = Res.drawable.ic_settings
    val Shapes: DrawableResource get() = Res.drawable.ic_shapes
    val Share: DrawableResource get() = Res.drawable.ic_share
    val Square: DrawableResource get() = Res.drawable.ic_square
    val Text: DrawableResource get() = Res.drawable.ic_text
    val Triangle: DrawableResource get() = Res.drawable.ic_triangle
    val Undo: DrawableResource get() = Res.drawable.ic_undo
    val UserAdd: DrawableResource get() = Res.drawable.ic_user_add
    val Users: DrawableResource get() = Res.drawable.ic_users
    val Visibility: DrawableResource get() = Res.drawable.ic_visibility
    val Warning: DrawableResource get() = Res.drawable.ic_warning
    val Wifi: DrawableResource get() = Res.drawable.ic_wifi
    val WifiOff: DrawableResource get() = Res.drawable.ic_wifi_off
    /** The PIN keypad's delete-last-digit key. */
    val Backspace: DrawableResource get() = Res.drawable.ic_backspace
    /** Quiz tile. */
    val Bolt: DrawableResource get() = Res.drawable.ic_bolt
    /** Connect AI tile. */
    val Sparkle: DrawableResource get() = Res.drawable.ic_sparkle
    /** Theme block: Light, Dark and System (half-filled circle). */
    val Sun: DrawableResource get() = Res.drawable.ic_sun
    val Moon: DrawableResource get() = Res.drawable.ic_moon
    val ThemeAuto: DrawableResource get() = Res.drawable.ic_theme_auto
}

@Composable
fun SbIcon(
    icon: DrawableResource,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
) {
    Icon(vectorResource(icon), contentDescription, modifier.size(size), tint)
}

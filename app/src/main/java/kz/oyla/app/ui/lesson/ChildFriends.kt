package kz.oyla.app.ui.lesson

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import kz.oyla.app.R
import kz.oyla.app.data.remote.dto.DeviceCatalogChild

/** Oylik's friends: every child has their own, so a card is recognised without reading. */
internal enum class ChildFriend(@DrawableRes val picture: Int, val light: Color, val deep: Color, val edge: Color) {
    STAR(R.drawable.friend_star, Color(0xFFD9DDF3), Color(0xFFA9B1DC), Color(0xFF4F5890)),
    LEAF(R.drawable.friend_leaf, Color(0xFFDDEBCB), Color(0xFFAFCF95), Color(0xFF55793F)),
    DROP(R.drawable.friend_drop, Color(0xFFD0E7F9), Color(0xFF97C6EC), Color(0xFF2F6C9E)),
    FLOWER(R.drawable.friend_flower, Color(0xFFFFE1E2), Color(0xFFF5B6BB), Color(0xFFA8606A)),
    MOON(R.drawable.friend_moon, Color(0xFFE7DDF5), Color(0xFFC4B0E2), Color(0xFF6E5795)),
    SUN(R.drawable.friend_sun, Color(0xFFFFE4C4), Color(0xFFFBC189), Color(0xFFAF6628)),
    HEART(R.drawable.friend_heart, Color(0xFFFFD9D2), Color(0xFFF3A396), Color(0xFFA03E36)),
    CLOUD(R.drawable.friend_cloud, Color(0xFFE9E8E6), Color(0xFFC6C6C8), Color(0xFF6A6A70)),
    FEATHER(R.drawable.friend_feather, Color(0xFFF1DFC2), Color(0xFFDDBB88), Color(0xFF7F5829)),
    SNOWFLAKE(R.drawable.friend_snowflake, Color(0xFFE4F1F8), Color(0xFFB9D9E8), Color(0xFF55819B)),
    TULIP(R.drawable.friend_tulip, Color(0xFFCDEDE8), Color(0xFF93D3CB), Color(0xFF37807A)),
    FLAME(R.drawable.friend_flame, Color(0xFFEFD6E2), Color(0xFFD29DB6), Color(0xFF7C3D5B));

    val face get() = Brush.verticalGradient(listOf(light, deep))

    companion object {
        /**
         * By the child's place in the centre: the first twelve all differ, and nobody's friend changes when others
         * join or leave. Older servers do not send the place: then by the id, where two children may share one.
         */
        fun of(child: DeviceCatalogChild): ChildFriend {
            child.friendNumber?.let { return entries[Math.floorMod(it, entries.size)] }
            val hash = child.id.fold(7) { h, c -> h * 31 + c.code }
            return entries[Math.floorMod(hash xor (hash ushr 15), entries.size)]
        }
    }
}

@Composable
internal fun FriendAvatar(child: DeviceCatalogChild, size: Dp) {
    val friend = ChildFriend.of(child)
    Box(Modifier.size(size).clip(CircleShape).background(Meadow.Paper), contentAlignment = Alignment.BottomCenter) {
        Image(painterResource(friend.picture), null, Modifier.size(size).padding(top = size * 0.06f, start = size * 0.04f, end = size * 0.04f))
    }
}

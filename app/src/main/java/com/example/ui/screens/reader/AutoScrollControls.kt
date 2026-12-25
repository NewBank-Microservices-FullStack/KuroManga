package com.example.ui.screens.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.CookieGold
import com.example.ui.theme.CookieSurfaceHighlight
import com.example.ui.theme.CookieSurfaceVariantDark
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure configuration and speed-mapping helpers for the reader auto page scroller.
 */
object AutoScrollConfig {
  const val MIN_SPEED = 0.25f
  const val MAX_SPEED = 3.0f
  const val DEFAULT_SPEED = 1.0f
  const val SPEED_STEP = 0.25f

  fun clampSpeed(speed: Float): Float {
    if (!speed.isFinite()) return DEFAULT_SPEED
    return speed.coerceIn(MIN_SPEED, MAX_SPEED)
  }

  fun stepSpeed(current: Float, delta: Float): Float {
    val next = clampSpeed(current) + delta
    val snapped = (next * 20f).roundToInt() / 20f
    return clampSpeed(snapped)
  }

  /**
   * Maps normalized speed multiplier (0.25x..3.0x) to vertical scroll velocity in dp/sec
   * for continuous Webtoon mode (~24 dp/s slowest, ~84 dp/s at 1.0x, ~244 dp/s at 3.0x).
   */
  fun speedToDpPerSecond(speed: Float): Float {
    val clamped = clampSpeed(speed)
    return 24f + (clamped - MIN_SPEED) * 80f
  }

  /**
   * Maps normalized speed multiplier (0.25x..3.0x) to the delay between automatic page turns
   * in horizontal paged modes (~18s slowest, 4.5s at 1.0x, 1.5s fastest).
   */
  fun speedToPageIntervalMs(speed: Float): Long {
    val clamped = clampSpeed(speed)
    return (4_500f / clamped).toLong().coerceIn(1_200L, 18_000L)
  }

  fun formatSpeedLabel(speed: Float): String {
    val clamped = clampSpeed(speed)
    val hundredths = (clamped * 100f).roundToInt()
    return if (hundredths % 10 == 0) {
      String.format(Locale.US, "%.1f×", hundredths / 100f)
    } else {
      String.format(Locale.US, "%.2f×", hundredths / 100f)
    }
  }
}

@Composable
fun AutoScrollFloatingDock(
  isPlaying: Boolean,
  isPagedMode: Boolean,
  reachedEnd: Boolean,
  speed: Float,
  expanded: Boolean,
  autoAdvanceCountdownSec: Int? = null,
  onTogglePlayPause: () -> Unit,
  onSpeedChange: (Float) -> Unit,
  onToggleExpanded: () -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier
) {
  val clampedSpeed = AutoScrollConfig.clampSpeed(speed)
  val speedLabel = AutoScrollConfig.formatSpeedLabel(clampedSpeed)
  val statusText = when {
    autoAdvanceCountdownSec != null && autoAdvanceCountdownSec > 0 ->
      stringResource(R.string.auto_advance_countdown, autoAdvanceCountdownSec)
    reachedEnd -> stringResource(R.string.auto_scroll_end_of_chapter)
    !isPlaying -> stringResource(R.string.auto_scroll_paused)
    isPagedMode -> stringResource(R.string.auto_scroll_paged_label)
    else -> stringResource(R.string.auto_scroll_title)
  }

  Surface(
    modifier = modifier
      .padding(horizontal = 14.dp)
      .widthIn(max = 420.dp)
      .fillMaxWidth()
      .testTag("auto_scroll_dock"),
    shape = RoundedCornerShape(20.dp),
    color = CookieSurfaceVariantDark.copy(alpha = 0.94f),
    tonalElevation = 6.dp,
    shadowElevation = 8.dp,
    border = BorderStroke(
      width = 1.dp,
      color = if (isPlaying) CookieGold.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f)
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
      ) {
        IconButton(
          onClick = onTogglePlayPause,
          colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (isPlaying) CookieGold else CookieSurfaceHighlight,
            contentColor = if (isPlaying) Color.Black else CookieGold
          ),
          modifier = Modifier.testTag("auto_scroll_play_pause_button")
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(
              if (isPlaying) R.string.auto_scroll_pause_cd else R.string.auto_scroll_play_cd
            )
          )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = statusText,
            style = MaterialTheme.typography.labelLarge.copy(
              fontWeight = FontWeight.SemiBold,
              color = if (reachedEnd || autoAdvanceCountdownSec != null) CookieGold else Color.White
            ),
            maxLines = 1
          )
          Text(
            text = if (isPagedMode) {
              val seconds = AutoScrollConfig.speedToPageIntervalMs(clampedSpeed) / 1000f
              String.format(Locale.US, "%s • %.1fs / page", speedLabel, seconds)
            } else {
              String.format(
                Locale.US,
                "%s • %d dp/s",
                speedLabel,
                AutoScrollConfig.speedToDpPerSecond(clampedSpeed).roundToInt()
              )
            },
            style = MaterialTheme.typography.labelSmall.copy(
              color = CookieGold,
              fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            modifier = Modifier.testTag("auto_scroll_speed_label")
          )
        }

        IconButton(
          onClick = onToggleExpanded,
          modifier = Modifier.testTag("auto_scroll_expand_button")
        ) {
          Icon(
            imageVector = if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
            contentDescription = stringResource(
              if (expanded) R.string.auto_scroll_collapse_cd else R.string.auto_scroll_expand_cd
            ),
            tint = Color.White.copy(alpha = 0.85f)
          )
        }

        IconButton(
          onClick = onClose,
          modifier = Modifier.testTag("auto_scroll_close_button")
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.auto_scroll_close_cd),
            tint = Color.White.copy(alpha = 0.85f)
          )
        }
      }

      AnimatedVisibility(
        visible = expanded,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically()
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, end = 2.dp, bottom = 4.dp)
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(
              onClick = { onSpeedChange(AutoScrollConfig.stepSpeed(clampedSpeed, -AutoScrollConfig.SPEED_STEP)) },
              enabled = clampedSpeed > AutoScrollConfig.MIN_SPEED,
              colors = IconButtonDefaults.iconButtonColors(
                containerColor = CookieSurfaceHighlight,
                contentColor = Color.White,
                disabledContainerColor = CookieSurfaceHighlight.copy(alpha = 0.45f),
                disabledContentColor = Color.White.copy(alpha = 0.35f)
              ),
              modifier = Modifier.testTag("auto_scroll_slower_button")
            ) {
              Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = stringResource(R.string.auto_scroll_slower_cd),
                modifier = Modifier.size(18.dp)
              )
            }

            Slider(
              value = clampedSpeed,
              onValueChange = { onSpeedChange(AutoScrollConfig.clampSpeed(it)) },
              valueRange = AutoScrollConfig.MIN_SPEED..AutoScrollConfig.MAX_SPEED,
              colors = SliderDefaults.colors(
                thumbColor = CookieGold,
                activeTrackColor = CookieGold,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
              ),
              modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
                .testTag("auto_scroll_speed_slider")
            )

            IconButton(
              onClick = { onSpeedChange(AutoScrollConfig.stepSpeed(clampedSpeed, AutoScrollConfig.SPEED_STEP)) },
              enabled = clampedSpeed < AutoScrollConfig.MAX_SPEED,
              colors = IconButtonDefaults.iconButtonColors(
                containerColor = CookieSurfaceHighlight,
                contentColor = Color.White,
                disabledContainerColor = CookieSurfaceHighlight.copy(alpha = 0.45f),
                disabledContentColor = Color.White.copy(alpha = 0.35f)
              ),
              modifier = Modifier.testTag("auto_scroll_faster_button")
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.auto_scroll_faster_cd),
                modifier = Modifier.size(18.dp)
              )
            }
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              text = stringResource(R.string.auto_scroll_speed_slow),
              color = Color.White.copy(alpha = 0.55f),
              fontSize = 10.sp
            )
            Text(
              text = stringResource(R.string.auto_scroll_speed_fast),
              color = Color.White.copy(alpha = 0.55f),
              fontSize = 10.sp
            )
          }
        }
      }
    }
  }
}

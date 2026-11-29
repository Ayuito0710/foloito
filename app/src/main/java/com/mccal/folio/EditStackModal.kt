@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

/**
 * Full-screen iOS-faithful Edit Smart Widget Stack modal (#Step 8 Pillar 3):
 * Top `+` & `Done` Prismal controls, centered live card showcase with `-` remove badges
 * and reorder arrows, indicator dots, and bottom circular Smart Rotate / Suggestions / Axis toggles.
 */
@Composable
internal fun EditStackModal(
    slot: Int,
    cards: List<Int>,
    options: SmartStackOptions,
    controller: WidgetController,
    onDismiss: () -> Unit,
    onAddToStack: () -> Unit,
    onRemoveCard: (Int) -> Unit,
    onMoveCard: (fromIndex: Int, toIndex: Int) -> Unit,
    onOptionsChange: (SmartStackOptions) -> Unit,
) {
    OverlayBackHandler(open = true, onClose = onDismiss)
    val context = LocalContext.current
    val swapped = LocalSwappedApps.current
    val listState = rememberLazyListState()

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(45f)
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("edit-stack-modal"),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = FolioSpace.XL.dp, vertical = FolioSpace.MEDIUM.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: (+) left, (Done) right — rendered in Prismal floating controls
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DuolioGlassContainer(
                    surface = DuolioGlassSurface.FLOATING_BUTTON,
                    cornerRadius = 999.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onAddToStack)
                        .testTag("edit-stack-add"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.add_widget_to_stack_cd),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }

                DuolioGlassContainer(
                    surface = DuolioGlassSurface.FLOATING_PILL,
                    cornerRadius = 999.dp,
                    modifier = Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .testTag("edit-stack-done"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.done),
                        color = Color.White,
                        fontSize = FolioType.SUBHEAD.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = FolioSpace.XL.dp),
                    )
                }
            }

            Spacer(Modifier.weight(0.5f))

            // Center showcase card carousel + external indicator dots
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                DuolioGlassContainer(
                    surface = DuolioGlassSurface.OPEN_FOLDER_CARD,
                    cornerRadius = FolioRadius.OPEN_FOLDER.dp,
                    modifier = Modifier
                        .width(304.dp)
                        .height(352.dp)
                        .clickable(remember { MutableInteractionSource() }, null) {},
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(FolioSpace.LARGE.dp),
                        verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                    ) {
                        itemsIndexed(cards, key = { idx, cardId -> "$cardId-$idx" }) { index, cardId ->
                            val label = widgetLabel(context, cardId, controller, swapped) ?: stringResource(R.string.widget)
                            StackEditCardItem(
                                cardId = cardId,
                                slot = slot,
                                label = label,
                                index = index,
                                totalCount = cards.size,
                                controller = controller,
                                onRemove = { onRemoveCard(cardId) },
                                onMoveUp = { if (index > 0) onMoveCard(index, index - 1) },
                                onMoveDown = { if (index < cards.lastIndex) onMoveCard(index, index + 1) },
                            )
                        }
                    }
                }

                Spacer(Modifier.width(FolioSpace.SMALL.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val activeDot = listState.firstVisibleItemIndex.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
                    repeat(cards.size) { i ->
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (i == activeDot) 0.95f else 0.35f)),
                        )
                    }
                }
            }

            Spacer(Modifier.weight(0.5f))

            // Bottom circular toggle cluster: Smart Rotate, Widget Suggestions, Swipe Direction
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = FolioSpace.MEDIUM.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Top,
            ) {
                StackBottomToggle(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.smart_rotate),
                    stateText = stringResource(if (options.smartRotate) R.string.stack_on else R.string.stack_off),
                    active = options.smartRotate,
                    tag = "edit-stack-smart-rotate",
                    onClick = { onOptionsChange(options.copy(smartRotate = !options.smartRotate)) },
                )
                StackBottomToggle(
                    icon = Icons.Rounded.AddBox,
                    title = stringResource(R.string.widget_suggestions),
                    stateText = stringResource(if (options.widgetSuggestions) R.string.stack_on else R.string.stack_off),
                    active = options.widgetSuggestions,
                    tag = "edit-stack-suggestions",
                    onClick = { onOptionsChange(options.copy(widgetSuggestions = !options.widgetSuggestions)) },
                )
                StackBottomToggle(
                    icon = if (options.swipeAxis == StackSwipeAxis.VERTICAL) Icons.Rounded.SwapVert else Icons.Rounded.SwapHoriz,
                    title = stringResource(R.string.stack_swipe_direction),
                    stateText = stringResource(options.swipeAxis.label),
                    active = options.swipeAxis == StackSwipeAxis.HORIZONTAL,
                    tag = "edit-stack-swipe-axis",
                    onClick = {
                        val nextAxis = if (options.swipeAxis == StackSwipeAxis.VERTICAL) {
                            StackSwipeAxis.HORIZONTAL
                        } else {
                            StackSwipeAxis.VERTICAL
                        }
                        onOptionsChange(options.copy(swipeAxis = nextAxis))
                    },
                )
            }
        }
    }
}

@Composable
private fun StackEditCardItem(
    cardId: Int,
    slot: Int,
    label: String,
    index: Int,
    totalCount: Int,
    controller: WidgetController,
    onRemove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(142.dp),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.TINY.dp)
                    .clip(RoundedCornerShape(FolioRadius.PANEL.dp)),
            ) {
                WidgetSlot(
                    id = cardId,
                    slot = -1,
                    controller = controller,
                    modifier = Modifier.fillMaxSize(),
                    onAdd = {},
                ) {
                    BuiltinWidgetCard(id = cardId, slot = slot, opensApp = false, onAdd = {})
                }
            }

            // Top-start iOS circular (-) remove badge (48dp hit box around 26dp pill)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .size(FolioTouch.MIN.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.remove_from_stack, label), onClick = onRemove)
                    .testTag("edit-stack-remove-$cardId"),
                contentAlignment = Alignment.TopStart,
            ) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.88f))
                        .border(0.5.dp, Color.Black.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.remove_from_stack, label),
                        tint = FolioColors.DuolioDarkInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Top-end compact reorder chevrons
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (index > 0) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.move_up_in_stack), onClick = onMoveUp)
                            .testTag("edit-stack-up-$cardId"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up_in_stack), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                if (index < totalCount - 1) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.move_down_in_stack), onClick = onMoveDown)
                            .testTag("edit-stack-down-$cardId"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down_in_stack), tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(FolioSpace.TINY.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = FolioType.FOOTNOTE.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StackBottomToggle(
    icon: ImageVector,
    title: String,
    stateText: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(86.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
    ) {
        DuolioGlassContainer(
            surface = DuolioGlassSurface.FLOATING_BUTTON,
            cornerRadius = 999.dp,
            tintOverride = if (active) Color.White.copy(alpha = 0.85f) else null,
            modifier = Modifier.size(56.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) FolioColors.DuolioDarkInk else Color.White,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(FolioSpace.SNUG.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = FolioType.CAPTION.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stateText,
            color = Color.White.copy(alpha = 0.70f),
            fontSize = FolioType.CAPTION.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

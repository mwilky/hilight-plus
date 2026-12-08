package com.mwilky.hilight.plus.core

import com.mwilky.hilight.plus.DEFAULT_BRIGHTNESS
import com.mwilky.hilight.plus.DEFAULT_SPEED
import com.mwilky.hilight.plus.DndMode
import com.mwilky.hilight.plus.PatternMode
import com.mwilky.hilight.plus.QuietHoursMode

/**
 * Tracks source notification keys separately from the display slots they share.
 * Standard mode uses [latestSourceKey] only; dismissing it does not restore an older source.
 */
internal class NotificationSlotTracker {

    data class Slot(
        val id: String,
        val pattern: PatternMode,
        val color: Long,
        val contributors: Set<String>,
        val requiresFaceDown: Boolean,
        val dndMode: DndMode,
        val quietHoursMode: QuietHoursMode,
        val quietStartMinutes: Int?,
        val quietEndMinutes: Int?,
        val brightness: Float,
        val speed: Float
    )

    data class AddResult(
        val slot: Slot,
        val changed: Boolean,
        val emptiedSlotId: String? = null
    )

    data class Removal(
        val slotId: String?,
        val slotEmptied: Boolean,
        val wasLatest: Boolean
    )

    private val slots = linkedMapOf<String, SlotEntry>()
    private val sourceToSlot = mutableMapOf<String, String>()
    private var latestSourceKey: String? = null

    fun add(
        sourceKey: String,
        slotId: String,
        pattern: PatternMode,
        color: Long,
        requiresFaceDown: Boolean = false,
        dndMode: DndMode = DndMode.INHERIT,
        quietHoursMode: QuietHoursMode = QuietHoursMode.INHERIT,
        quietStartMinutes: Int? = null,
        quietEndMinutes: Int? = null,
        becomeLatest: Boolean = true,
        brightness: Float = DEFAULT_BRIGHTNESS,
        speed: Float = DEFAULT_SPEED
    ): AddResult {
        val next = Slot(
            id = slotId,
            pattern = pattern,
            color = color,
            contributors = emptySet(),
            requiresFaceDown = requiresFaceDown,
            dndMode = dndMode,
            quietHoursMode = quietHoursMode,
            quietStartMinutes = quietStartMinutes,
            quietEndMinutes = quietEndMinutes,
            brightness = brightness,
            speed = speed
        )
        val previous = sourceToSlot[sourceKey]?.let { slots[it] }
        val unchanged = previous != null && previous.spec == next && sourceKey in previous.contributors

        val previousSlotId = sourceToSlot[sourceKey]
        val emptiedSlotId = if (previousSlotId != null && previousSlotId != slotId && detach(sourceKey, previousSlotId)) {
            previousSlotId
        } else {
            null
        }

        val entry = slots.getOrPut(slotId) { SlotEntry(next) }
        entry.spec = next
        entry.contributors.add(sourceKey)
        sourceToSlot[sourceKey] = slotId
        // Keep slots and latestSourceKey in sync with what the daemon displays: an unchanged
        // re-post isn't re-sent to the daemon, so it must neither reorder slots nor steal latest.
        if (!unchanged) {
            slots.remove(slotId)
            slots[slotId] = entry
            if (becomeLatest) {
                latestSourceKey = sourceKey
            }
        }
        return AddResult(entry.snapshot(), changed = !unchanged, emptiedSlotId = emptiedSlotId)
    }

    fun remove(sourceKey: String): Removal {
        val slotId = sourceToSlot.remove(sourceKey)
        val wasLatest = latestSourceKey == sourceKey
        if (wasLatest) {
            latestSourceKey = null
        }
        if (slotId == null) {
            return Removal(slotId = null, slotEmptied = false, wasLatest = wasLatest)
        }
        return Removal(slotId = slotId, slotEmptied = detach(sourceKey, slotId), wasLatest = wasLatest)
    }

    fun pruneMissing(activeSourceKeys: Set<String>): List<Removal> {
        return sourceToSlot.keys.filter { it !in activeSourceKeys }.map { remove(it) }
    }

    fun clear() {
        slots.clear()
        sourceToSlot.clear()
        latestSourceKey = null
    }

    fun slotsInOrder(): List<Slot> = slots.values.map { it.snapshot() }

    fun latestSlot(): Slot? = latestSourceKey?.let { sourceToSlot[it] }?.let { slots[it]?.snapshot() }

    fun hasRestrictedSlot(): Boolean = slots.values.any { it.spec.requiresFaceDown }

    fun contributorCount(slotId: String): Int = slots[slotId]?.contributors?.size ?: 0

    val sourceCount: Int get() = sourceToSlot.size

    fun sourceKeys(): Set<String> = sourceToSlot.keys.toSet()

    private fun detach(sourceKey: String, slotId: String): Boolean {
        val slot = slots[slotId] ?: return false
        slot.contributors.remove(sourceKey)
        if (slot.contributors.isEmpty()) {
            slots.remove(slotId)
            return true
        }
        return false
    }

    private class SlotEntry(
        var spec: Slot,
        val contributors: MutableSet<String> = linkedSetOf()
    ) {
        fun snapshot(): Slot = spec.copy(contributors = contributors.toSet())
    }
}

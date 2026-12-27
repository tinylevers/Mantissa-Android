package dev.kosuke.mantissa.core

/**
 * Whether one formula is another that has been typed on: everything that was there is still there, and what
 * is new is at the end. The history uses it to tell a formula that was only half typed from one worth keeping
 * beside the next.
 */
object TypedOn {
    fun isTypedOn(earlier: List<List<MathNode>>, later: List<List<MathNode>>): Boolean {
        // Earlier equations of a system are as they were, the last one may have grown, and more may follow.
        val last = earlier.lastOrNull() ?: return false
        if (later.size < earlier.size) return false
        val index = earlier.size - 1
        return earlier.subList(0, index) == later.subList(0, index) && grows(last, later[index])
    }

    private fun grows(earlier: List<MathNode>, later: List<MathNode>): Boolean {
        var shared = 0
        while (shared < earlier.size && shared < later.size && earlier[shared] == later[shared]) shared += 1
        if (shared == earlier.size) return true
        if (shared >= later.size) return false
        // The fraction key takes what is before it as the numerator.
        val next = later[shared]
        if (next is MathNode.Fraction && next.numerator == earlier.subList(shared, earlier.size)) return true
        // Otherwise only the last node may differ, and only by having been typed into.
        return shared == earlier.size - 1 && grows(earlier[shared], later[shared])
    }

    private fun grows(earlier: MathNode, later: MathNode): Boolean {
        val count = earlier.slotCount
        if (count == 0 || later.slotCount != count) return false
        // The same structure: with the other's slots put in, one becomes the other.
        val filled = (0 until count).fold(earlier) { node, slot -> node.replacingSlot(slot, later.slot(slot)) }
        if (filled != later) return false
        val changed = (0 until count).firstOrNull { earlier.slot(it) != later.slot(it) } ?: return false
        // One slot has been typed on; the ones after it are as they were, or had nothing in them yet.
        return grows(earlier.slot(changed), later.slot(changed)) &&
            (changed + 1 until count).all { earlier.slot(it).isEmpty() || earlier.slot(it) == later.slot(it) }
    }
}

package com.vegspro.minicraft3d.game

enum class BlockType(val id: Byte, val solid: Boolean, val color: FloatArray) {
    AIR(0, false, floatArrayOf(0f, 0f, 0f, 0f)),
    GRASS(1, true, floatArrayOf(0.3f, 0.7f, 0.25f, 1f)),
    DIRT(2, true, floatArrayOf(0.55f, 0.35f, 0.2f, 1f)),
    STONE(3, true, floatArrayOf(0.55f, 0.55f, 0.55f, 1f)),
    WOOD(4, true, floatArrayOf(0.45f, 0.28f, 0.12f, 1f)),
    LEAVES(5, true, floatArrayOf(0.2f, 0.55f, 0.2f, 1f)),
    SAND(6, true, floatArrayOf(0.85f, 0.78f, 0.5f, 1f)),
    WATER(7, false, floatArrayOf(0.2f, 0.4f, 0.85f, 0.6f)),
    BEDROCK(8, true, floatArrayOf(0.15f, 0.15f, 0.15f, 1f));

    companion object {
        fun fromId(id: Byte): BlockType = entries.find { it.id == id } ?: AIR
    }
}

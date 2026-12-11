package com.visioncore.app.security

import com.visioncore.app.data.model.ChainBlockChallenge
import com.visioncore.app.data.model.ChainLockDifficulty
import com.visioncore.app.data.model.ChainLockState
import java.security.MessageDigest
import java.security.SecureRandom

sealed class ChainStepOutcome {
    data class AdvancedToNextBlock(val state: ChainLockState) : ChainStepOutcome()
    data class AdvancedToNextLevel(val state: ChainLockState) : ChainStepOutcome()
    data class ResetToBeginning(
        val state: ChainLockState,
        val confirmedAttackTrigger: Boolean
    ) : ChainStepOutcome()

    data object FullyCleared : ChainStepOutcome()
}

class ChainLockEngine(
    private val random: SecureRandom = SecureRandom()
) {
    private var state = ChainLockState()

    fun currentState(): ChainLockState = state

    fun activateAttackerChainLock(reason: String): ChainLockState {
        val blocks = generateBlocksFor(ChainLockDifficulty.LEVEL_1, seedPrefix = "ROOT")
        state = ChainLockState(
            isActive = true,
            currentLevel = ChainLockDifficulty.LEVEL_1,
            currentBlockIndex = 0,
            blocksForCurrentLevel = blocks,
            resetCount = state.resetCount,
            lastStatusMessage = "Attacker Chain Lock active: $reason"
        )
        return state
    }

    fun submitBlockAnswer(userInput: String): ChainStepOutcome {
        if (!state.isActive) return ChainStepOutcome.FullyCleared

        val activeBlock = state.blocksForCurrentLevel.getOrNull(state.currentBlockIndex)
            ?: return resetToLevel1("Missing block state — restarting chain.")

        val normalizedInput = userInput.trim().uppercase()
        if (normalizedInput != activeBlock.targetToken) {
            return resetToLevel1("Wrong block! Chain reset to Level 1 with fresh block.")
        }

        val nextBlockIndex = state.currentBlockIndex + 1
        if (nextBlockIndex < state.blocksForCurrentLevel.size) {
            state = state.copy(
                currentBlockIndex = nextBlockIndex,
                lastStatusMessage = "Block ${nextBlockIndex}/${state.blocksForCurrentLevel.size} verified. Continue chain."
            )
            return ChainStepOutcome.AdvancedToNextBlock(state)
        }

        val nextDifficulty = when (state.currentLevel) {
            ChainLockDifficulty.LEVEL_1 -> ChainLockDifficulty.LEVEL_2
            ChainLockDifficulty.LEVEL_2 -> ChainLockDifficulty.LEVEL_3
            ChainLockDifficulty.LEVEL_3 -> ChainLockDifficulty.LEVEL_4
            ChainLockDifficulty.LEVEL_4 -> ChainLockDifficulty.LEVEL_5
            ChainLockDifficulty.LEVEL_5 -> null
        }

        if (nextDifficulty == null) {
            state = ChainLockState(isActive = false, lastStatusMessage = "Chain Lock cleared.")
            return ChainStepOutcome.FullyCleared
        }

        val lastBlockHash = sha256Prefix(activeBlock.targetToken + activeBlock.prevBlockHashPrefix)
        val nextBlocks = generateBlocksFor(nextDifficulty, seedPrefix = lastBlockHash)
        state = state.copy(
            currentLevel = nextDifficulty,
            currentBlockIndex = 0,
            blocksForCurrentLevel = nextBlocks,
            lastStatusMessage = "Unlocked ${nextDifficulty.label}"
        )
        return ChainStepOutcome.AdvancedToNextLevel(state)
    }

    private fun resetToLevel1(message: String): ChainStepOutcome.ResetToBeginning {
        val nextResets = state.resetCount + 1
        val freshBlocks = generateBlocksFor(ChainLockDifficulty.LEVEL_1, seedPrefix = "RESET$nextResets")
        state = ChainLockState(
            isActive = true,
            currentLevel = ChainLockDifficulty.LEVEL_1,
            currentBlockIndex = 0,
            blocksForCurrentLevel = freshBlocks,
            resetCount = nextResets,
            lastStatusMessage = message
        )
        // Confirmed attack if attacker keeps failing chain blocks repeatedly
        val confirmedAttack = nextResets >= CONFIRMED_ATTACK_RESET_THRESHOLD
        return ChainStepOutcome.ResetToBeginning(state, confirmedAttackTrigger = confirmedAttack)
    }

    private fun generateBlocksFor(
        difficulty: ChainLockDifficulty,
        seedPrefix: String
    ): List<ChainBlockChallenge> {
        var prevHash = sha256Prefix(seedPrefix + System.nanoTime())
        val list = mutableListOf<ChainBlockChallenge>()
        for (idx in 0 until difficulty.blockCount) {
            val token = generateToken(difficulty.digitsPerBlock)
            val shift = (idx + difficulty.levelNumber) % 5 + 1
            val encoded = caesarShift(token, shift)
            val checksum = sha256Prefix("$prevHash:$token").take(4)
            list.add(
                ChainBlockChallenge(
                    blockIndex = idx,
                    prevBlockHashPrefix = prevHash,
                    targetToken = token,
                    promptHint = "Block ${idx + 1}/${difficulty.blockCount} • PrevHash $prevHash • Check $checksum • Decode ($encoded) shift -$shift"
                )
            )
            prevHash = sha256Prefix("$prevHash:$token")
        }
        return list
    }

    private fun caesarShift(token: String, shift: Int): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(token.length) {
            for (ch in token) {
                val pos = alphabet.indexOf(ch)
                if (pos >= 0) {
                    append(alphabet[(pos + shift) % alphabet.length])
                } else {
                    append(ch)
                }
            }
        }
    }

    private fun generateToken(length: Int): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(length) {
            repeat(length) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    private fun sha256Prefix(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(4).joinToString("") { "%02X".format(it) }
    }

    companion object {
        const val CONFIRMED_ATTACK_RESET_THRESHOLD = 3
    }
}

package com.elvi.tvremote.protocol

/**
 * One remote session's text edit counters. Do not retain app names, labels or TV field values.
 * Some TVs send unrelated batch counters after reporting the focused field. Prefer the latter
 * until the next app/field notification, as observed in androidtvremote2 issue 51.
 */
internal data class RemoteImeState(
    val imeCounter: Long = 0,
    val fieldCounter: Long = 0,
    private val explicitIme: Boolean = false,
    private val explicitField: Boolean = false,
    val fieldReported: Boolean = false,
) {
    fun update(message: Proto.Message): RemoteImeState {
        var state = this
        message.message(20)?.let { inject ->
            // A new app may supply no counters at all. Never inherit the old app's counters.
            val ime = inject.message(1)?.number(1) ?: 0L
            val field = inject.message(2)
            val counter = field?.number(1) ?: 0L
            state = RemoteImeState(ime, counter, ime != 0L, counter != 0L, field != null)
        }
        message.message(22)?.message(2)?.let { field ->
            state = state.copy(fieldCounter = field.number(1), explicitField = true, fieldReported = true)
        }
        message.message(21)?.let { batch ->
            state = state.copy(
                imeCounter = if (state.explicitIme) state.imeCounter else batch.number(1),
                fieldCounter = if (state.explicitField) state.fieldCounter else batch.number(2),
                fieldReported = state.fieldReported || (batch.has(1) && batch.has(2)),
            )
        }
        return state
    }
}

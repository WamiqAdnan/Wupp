package com.wa.beastclient.core.service

import androidx.annotation.StringRes
import com.wa.beastclient.R

/** Why there is no linking code (#818). The names come from the bridge (`pair_code.rs`). */
enum class PairCodeError(@StringRes val message: Int) {
    PAIR_BAD_NUMBER(R.string.pair_code_bad_number),
    PAIR_ENGINE_STOPPED(R.string.pair_code_failed),
    PAIR_NO_CONNECTION(R.string.pair_code_no_connection),
    PAIR_TOO_MANY(R.string.pair_code_too_many),
    PAIR_NOT_AVAILABLE(R.string.pair_code_not_available),
    PAIR_FAILED(R.string.pair_code_failed);

    companion object {
        fun of(error: Throwable?): PairCodeError =
            entries.firstOrNull { it.name == error?.message?.trim() } ?: PAIR_FAILED
    }
}

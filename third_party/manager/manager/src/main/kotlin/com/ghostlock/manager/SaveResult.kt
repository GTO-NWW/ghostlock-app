package com.ghostlock.manager

/** Outcome of [ManagerRepository.saveAppProfile]; the UI maps it to text. */
sealed interface SaveResult {
    data object Ok : SaveResult

    /** A value the kernel would refuse or silently drop, see [AppProfileRules]. */
    data class Invalid(val problem: AppProfileRules.Problem) : SaveResult

    data class Failed(val message: String) : SaveResult
}

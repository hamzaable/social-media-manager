package com.mediamanager.automation.rules

data class ValidationResult(val errors: List<String>, val warnings: List<String>) {
    val ok get() = errors.isEmpty()
}

object RulesValidator {

    fun validate(r: RulesFile): ValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        r.screens.groupBy { it.id }.filter { it.value.size > 1 }.keys.forEach { errors += "duplicate screen id: $it" }
        val commits = r.screens.flatMap { s -> s.actions.filter { it.commit }.map { s.id } }
        if (commits.size != 1) errors += "exactly one commit action required, found ${commits.size}"
        if (r.screens.none { s -> s.flow == "post" && s.actions.any { it.type == ActionType.DONE } }) errors += "no DONE screen in the post flow"
        if (r.screens.none { it.handle != null }) errors += "no screen with a handle rule"
        if (r.screens.none { s -> s.flow == "switch" && s.actions.any { it.type == ActionType.DONE } }) warnings += "no account switching (switch flow has no DONE screen)"
        if (r.packageNames.isEmpty()) errors += "no package names"
        if (r.supportedAppVersions.isEmpty()) errors += "no supported app versions"

        r.screens.forEach { s ->
            if (s.flow !in setOf("handle", "switch", "post", "any", "dryrun")) errors += "${s.id}: unknown flow '${s.flow}'"
            if (s.match.all.isEmpty()) errors += "${s.id}: match.all is empty"
            s.actions.forEach { a ->
                if (a.type in setOf(ActionType.TAP, ActionType.SET_CAPTION) && a.target == null) errors += "${s.id}: ${a.type} without target"
                if (a.commit && a.type != ActionType.TAP) errors += "${s.id}: commit must be a TAP"
            }
            if (s.stop == null && s.actions.isEmpty()) warnings += "${s.id}: no actions and not a stop screen"
            (s.match.all + s.match.none + s.actions.mapNotNull { it.target }).forEach { sel ->
                if (sel.viewId != null && sel.text == null && sel.textStartsWith == null && sel.textContains == null &&
                    sel.desc == null && sel.descContains == null && sel.hint == null
                ) warnings += "${s.id}: selector uses only a view id (${sel.viewId}); ids change between versions"
            }
        }

        // Two screens in the same flow whose "all" lists are equal, or one a subset of the other with an empty "none".
        val byFlow = r.screens.groupBy { it.flow }
        for ((_, list) in byFlow) for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]
            val b = list[j]
            val aAll = a.match.all.toSet()
            val bAll = b.match.all.toSet()
            val close = aAll == bAll ||
                (aAll.containsAll(bAll) && b.match.none.isEmpty()) ||
                (bAll.containsAll(aAll) && a.match.none.isEmpty())
            if (close) warnings += "${a.id} and ${b.id} may match the same screen"
        }
        return ValidationResult(errors, warnings)
    }
}

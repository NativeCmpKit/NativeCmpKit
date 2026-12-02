package io.github.apdelrahman1911.nativecmpkit.ui.dropdown

/** Immutable snapshots retire retained native actions when descriptor identity changes. */
internal class DropDownActionState {
    private var disposed = false
    private var revision = Any()
    private var sectionIdentities: List<AdaptiveDropDownSection> = emptyList()
    private var sectionItemIdentities: List<List<AdaptiveDropDownItem>> = emptyList()

    var items: List<AdaptiveDropDownItem> = emptyList()
        private set
    var sections: List<AdaptiveDropDownSection> = emptyList()
        private set

    fun updateModel(
        newItems: List<AdaptiveDropDownItem>,
        newSections: List<AdaptiveDropDownSection>,
    ): Boolean {
        if (disposed) return false
        val unchanged = sameIdentities(items, newItems) &&
            sameIdentities(sectionIdentities, newSections) &&
            newSections.indices.all { sameIdentities(sectionItemIdentities[it], newSections[it].items) }
        if (unchanged) return false
        revision = Any()
        items = newItems.toList()
        sectionIdentities = newSections.toList()
        sectionItemIdentities = newSections.map { it.items.toList() }
        sections = newSections.mapIndexed { index, section ->
            section.copy(items = sectionItemIdentities[index])
        }
        return true
    }

    fun callback(
        itemIndex: Int,
        sectionIndex: Int? = null,
        canInvoke: () -> Boolean,
    ): () -> Unit {
        val owner = revision
        return action@{
            if (disposed || revision !== owner) return@action
            val item = if (sectionIndex == null) items.getOrNull(itemIndex)
                else sections.getOrNull(sectionIndex)?.items?.getOrNull(itemIndex)
            if (item != null && !item.isDisabled && canInvoke()) item.onClick()
        }
    }

    fun dispose() {
        disposed = true
        revision = Any()
        items = emptyList()
        sections = emptyList()
        sectionIdentities = emptyList()
        sectionItemIdentities = emptyList()
    }
}

private fun <T : Any> sameIdentities(first: List<T>, second: List<T>): Boolean =
    first.size == second.size && first.indices.all { first[it] === second[it] }

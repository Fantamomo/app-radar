package com.fantamomo.slack.radar.model

/**
 * Everything known about one app: the [id] and [name], plus one [Section] per [AppInfoSource] that had something to say.
 */
data class AppInfo(
    val id: String,
    val name: String,
    val sections: List<Section> = emptyList(),
) {
    data class Section(val title: String, val fields: List<Field>)

    /**
     * One piece of information. The [kind] says how it is shown in Slack:
     * - [Kind.SHORT]: a label/value pair in a two column grid (the default)
     * - [Kind.LONG]: a full width paragraph, for longer texts such as a description
     * - [Kind.IMAGE]: [value] is an image URL; the first one becomes the app's icon
     * - [Kind.LINK]: [value] is a URL, shown as a button labelled [label]
     */
    data class Field(val label: String, val value: String, val kind: Kind = Kind.SHORT) {
        enum class Kind { SHORT, LONG, IMAGE, LINK }
    }
}

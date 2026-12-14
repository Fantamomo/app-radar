package com.fantamomo.slack.radar.model

import com.fantamomo.slack.radar.slack.blocks.Card
import com.fantamomo.slack.radar.slack.blocks.ChartSeries
import com.fantamomo.slack.radar.slack.blocks.ChartType
import com.fantamomo.slack.radar.slack.blocks.TableCell
import com.fantamomo.slack.radar.slack.blocks.TagColor

/**
 * Everything known about one app. The header part ([iconUrl], [description], [tags], [links]) is collected from all
 * sources, [sections] has one entry per source that had something to say.
 */
data class AppInfo(
    val id: String,
    val name: String,
    val iconUrl: String? = null,
    val description: String? = null,
    val tags: List<Tag> = emptyList(),
    val links: List<Link> = emptyList(),
    val sections: List<Section> = emptyList(),
) {
    data class Section(val title: String, val items: List<Item>, val subtitle: String? = null, val collapsed: Boolean = false)

    data class Tag(val text: String, val color: TagColor = TagColor.GRAY)

    data class Link(val label: String, val url: String)

    /**
     * One piece of information, each kind has its own look in Slack.
     *
     * Texts are escaped before they are shown, unless `mrkdwn` is set: then the text is Slack mrkdwn as it is
     * (for mentions such as `<@U123>`, dates or code), and the source must escape user written parts itself.
     */
    sealed interface Item {
        /** A label/value pair in a two column grid. */
        data class Fact(val label: String, val value: String, val mrkdwn: Boolean = false) : Item

        /** A full width paragraph, for longer texts. */
        data class Paragraph(val label: String?, val text: String, val mrkdwn: Boolean = false) : Item

        /** A row of colored tags with a label, e.g. scopes. */
        data class Tags(val label: String, val tags: List<Tag>) : Item

        /** A list where every entry starts with a colored tag, e.g. review notes ("High: reads direct messages"). */
        data class Notes(val label: String, val notes: List<Note>) : Item

        data class Note(val tag: Tag, val text: String)

        data class Chart(
            val title: String,
            val type: ChartType,
            val categories: List<String>,
            val series: List<ChartSeries>,
            val xLabel: String? = null,
            val yLabel: String? = null,
        ) : Item

        /** Small tables are shown inside their section, larger ones as a sortable, paged table below it. */
        data class Table(val caption: String, val header: List<String>, val rows: List<List<TableCell>>) : Item

        /** Shown side by side as a carousel. */
        data class Cards(val cards: List<Card>) : Item
    }
}

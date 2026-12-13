package com.fantamomo.slack.radar.info

import com.fantamomo.slack.radar.App
import com.fantamomo.slack.radar.data.SharedData
import com.fantamomo.slack.radar.model.AppInfo
import com.fantamomo.slack.radar.model.AppInfoSource
import com.fantamomo.slack.radar.slack.string
import io.ktor.client.request.*
import io.ktor.client.statement.*
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object GeneralAppInfoSource : AppInfoSource {
    override val title: String = "General"

    // example
    // {
    //  "ok": true,
    //  "app_profile": {
    //    "id": "ALZPTJAP2",
    //    "name": "orpheus",
    //    "developer_name": null,
    //    "desc": "Howdy!",
    //    "commands": {
    //      "\/address": {
    //        "usage": "",
    //        "desc": "View\/edit your address",
    //        "name": "\/address",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/disable-haiku": {
    //        "usage": "",
    //        "desc": "no more haikus. sad!",
    //        "name": "\/disable-haiku",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/enable-haiku": {
    //        "usage": "",
    //        "desc": "allow orpheus to haiku you again",
    //        "name": "\/enable-haiku",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/my-email": {
    //        "usage": "",
    //        "desc": "Check what address is used by HQ",
    //        "name": "\/my-email",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/roll": {
    //        "usage": "1d20",
    //        "desc": "roll some dice!",
    //        "name": "\/roll",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/dino_test2": {
    //        "usage": "",
    //        "desc": "awawawa",
    //        "name": "\/dino_test2",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      },
    //      "\/airtable": {
    //        "usage": "(admin only)",
    //        "desc": "Get user's Airtable record",
    //        "name": "\/airtable",
    //        "type": "app",
    //        "app": "ALZPTJAP2"
    //      }
    //    },
    //    "is_xoxa_app": false,
    //    "app_user_id": "",
    //    "long_desc": "",
    //    "long_desc_formatted": "",
    //    "url": "",
    //    "support_url": "",
    //    "config_url": "https:\/\/hackclub.slack.com\/services\/BLZQSTWQM",
    //    "is_directory_published": false,
    //    "is_directory_approved": false,
    //    "is_distributed": false,
    //    "is_slack_integration": false,
    //    "youtube_url": "",
    //    "app_card_color": "#e42d42",
    //    "installation_summary": "<@U09ULFV88KU> added orpheus to this workspace.",
    //    "user_can_manage": false,
    //    "team_id": "T0266FRGM",
    //    "is_external": false,
    //    "is_installed": true,
    //    "is_workflow_app": false,
    //    "owner_ids": [],
    //    "org_status": "workspace_only",
    //    "security_compliance": {},
    //    "is_certified": false,
    //    "is_ai_app": false,
    //    "is_agent_app": false,
    //    "is_search_app": false,
    //    "is_agent_response_mode_enabled": false,
    //    "enterprise_id": "E09V59WQY1E",
    //    "date_installed": 1564702000,
    //    "categories": {},
    //    "icons": {
    //      "image_32": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_32.png",
    //      "image_48": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_48.png",
    //      "image_64": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_64.png",
    //      "image_72": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_72.png",
    //      "image_96": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_96.png",
    //      "image_128": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_128.png",
    //      "image_192": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_192.png",
    //      "image_512": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_512.png",
    //      "image_1024": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_1024.png",
    //      "image_36": "https:\/\/avatars.slack-edge.com\/2021-06-04\/2138423189875_3ef6bce08a7e42128995_36.png"
    //    },
    //    "bot_user": {
    //      "id": "UM1L1C38X",
    //      "username": "orpheus3",
    //      "memberships_count": 4614
    //    },
    //    "auth": {
    //      "created_by": "U09ULFV88KU",
    //      "date_created": "1785867714",
    //      "scopes": [
    //        "channels:history",
    //        "groups:history",
    //        "im:history",
    //        "mpim:history",
    //        "reactions:read",
    //        "channels:read",
    //        "files:read",
    //        "groups:read",
    //        "im:read",
    //        "mpim:read",
    //        "users:read",
    //        "users:read.email",
    //        "calls:read",
    //        "dnd:read",
    //        "remote_files:read",
    //        "team:read",
    //        "usergroups:read",
    //        "users.profile:read",
    //        "remote_files:share",
    //        "remote_files:write",
    //        "chat:write.customize",
    //        "app_mentions:read",
    //        "channels:join",
    //        "channels:manage",
    //        "chat:write",
    //        "files:write",
    //        "groups:write",
    //        "im:write",
    //        "mpim:write",
    //        "pins:write",
    //        "reactions:write",
    //        "calls:write",
    //        "commands",
    //        "users:write"
    //      ],
    //      "username": "orpheus3",
    //      "full_name": "orpheus",
    //      "real_name": "orpheus",
    //      "icons": {
    //        "image_original": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_original.png",
    //        "image_24": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_24.png",
    //        "image_32": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_32.png",
    //        "image_48": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_48.png",
    //        "image_72": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_72.png",
    //        "image_192": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_192.png",
    //        "image_512": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_512.png",
    //        "image_1024": "https:\/\/avatars.slack-edge.com\/2026-08-04\/11776394996416_91041cc5f24143b3c568_1024.png"
    //      }
    //    },
    //    "is_shown_as_agent": false,
    //    "is_interactable": true
    //  },
    //  "directory_payload_public": {}
    //}

    override suspend fun load(app: AppInfoSource.App): List<AppInfo.Field> {
        val fields = mutableListOf<AppInfo.Field>()
        val response = SharedData.client.get("https://slack.com/api/apps.profile.get") {
            parameter("token", App.config.SLACK_CLIENT_ENTERPRISE_TOKEN)
            header("Cookie", "d=${App.config.SLACK_CLIENT_COOKIE}")

            parameter("app", app.id)
        }
        val bodyAsText = response.bodyAsText()
        val jsonObject = SharedData.json.parseToJsonElement(bodyAsText).jsonObject
        val appProfile = jsonObject["app_profile"]!!.jsonObject
        appProfile["icons"]?.jsonObject?.string("image_192")?.let {
            fields.add(AppInfo.Field("Icon", it, AppInfo.Field.Kind.IMAGE))
        }
        fields.add(AppInfo.Field("Description", appProfile.string("desc")!!, AppInfo.Field.Kind.LONG))
        fields.add(AppInfo.Field("Membership Count", appProfile["bot_user"]!!.jsonObject["memberships_count"]!!.jsonPrimitive.int.toString()))
        fields.add(AppInfo.Field("Org Status", appProfile.string("org_status")!!))
        appProfile.string("url")?.takeIf { it.isNotBlank() }?.let {
            fields.add(AppInfo.Field("Website", it, AppInfo.Field.Kind.LINK))
        }
        appProfile.string("support_url")?.takeIf { it.isNotBlank() }?.let {
            fields.add(AppInfo.Field("Support", it, AppInfo.Field.Kind.LINK))
        }
        return fields
    }
}
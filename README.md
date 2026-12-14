# app-radar

App Radar is a simple slack app that give you infos about slack apps.

## Installation

It simple, use the [manifest.json](manifest.json) to create a new slack app, than (if you use http mode), set the response URLs correctly:

- For commands set it to: `https://<your-domain>/slack/commands`
- For events set it to: `https://<your-domain>/slack/events`
- For interactivity set it to: `https://<your-domain>/slack/interactivity`

Or you could not change anything and just use Socket mode.

The app needs the following environment variables:

| Name                          | Description                                                                    | Requiered | Default Value |
|-------------------------------|--------------------------------------------------------------------------------|-----------|---------------|
| SLACK_BOT_TOKEN               | The Bot token of the slack app                                                 | Yes       | -             |
| SLACK_USER_TOKEN              | The User token of the slack app                                                | No        | -             |
| SLACK_APP_TOKEN               | The App token, needed for socket Mode                                          | No        | -             |
| SLACK_SIGNING_SECRET          | The signing secret to verify that requests are from slack                      | No        | -             |
| SLACK_CLIENT_COOKIE           | The d-cookie of the user account                                               | No        | -             |
| SLACK_CLIENT_WORKSPACE_TOKEN  | The workspace token of the user account                                        | No        | -             |
| SLACK_CLIENT_ENTERPRISE_TOKEN | The enterprise token of the user account                                       | No        | -             |
| SLACK_TEAM_ID                 | The id of the workspace                                                        | No        | -             |
| SLACK_MAIN_CHANNEL            | The id of the channel where just writing a top level message, notified the bot | No        | -             |
| SLACK_COMMAND                 | The command, must be the same as in the manifest and must start with /         | No        | /app-radar    |
| PORT                 | The port of the HTTP server| No        | 8080    |
| POSTGRES_URL                 | The url of the Postgres DB| Yes        | -    |
| POSTGRES_USER                 | The user of the postgres| Yes        | -    |
| POSTGRES_PASSWORD                 | The password of the postgres| Yes        | -    |

We need the user account credentials to access some apis that are normally not accessible to apps and are undocumented.

The Server always runs and responses to `/healthz` requests for it to receive commands, events and interactions the `SLACK_SIGNING_SECRET` needs to be provided. If the `SLACK_APP_TOKEN` is set it will connect to the Slack via Websockets.

## How to use

You can use the bot via the following ways:
- **DM it**, it will respond to the message
- **Post a message in a MAIN_CHANNEL**, it will also respond to the message, but in the thread, so that the channel is not flooded with messages.
- **Use the command**, it will send a emphatic message that only you can see**
- **Mention it**, mention it anywhere and it will respond
- **App Home**, open the app home, can enter one of the things the app understands

You need to provide something to the bot, so that it knows what you want, it can read the following:
- **App Id**, the id of an app (e.g. `A012345678`)
- **Bot Id**, an id that belongs to an app (e.g. `B012345678`)
- **User Id**, the id of an bot user (e.g. `U012345678`)
- **Mention it**, mention the bot user directly (e.g. `@My-Super-App`)
- **The marketplace URL**, the url of the marketplace (e.g. `https://hackclub.slack.com/marketplace/A0CQNGAKUM9-app-radar`)
- **An name**, the name of the app (e.g. `My-Super-App`)

If it doesn't know what you mean, it will tell what it can understand, but if you provide it with a name that does not match any app exactly but some it will show a list of possible apps and you can select one of them.

## Future

I will add some new features in the future:
1. Provide a user, and it will tell you all apps the user installed
2. Better understand of the app statistics
3. and many more...
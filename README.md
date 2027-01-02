# Gramps MCP

A remote [MCP](https://modelcontextprotocol.io) server for [Gramps Web](https://www.grampsweb.org). It lets Claude and other agents work with your family tree under your own Gramps Web account.

- **Sign-in is built in.** People sign in with their Gramps Web user name and password on a page of this server, and agents connect through OAuth. No proxy is needed in front of it. Everyone works with the rights of their own account.
- **Records have names.** A record is always its Gramps ID together with its name, `I0044 Lewis Garner`, in answers and in arguments. If the name does not fit the ID, the call is refused.
- **You see what has changed.** After an edit, clients that support [MCP Apps](https://modelcontextprotocol.io/extensions/apps/overview) show a card with the old and the new values, read from the tree itself. The card does not ask for confirmation.
- **Every edit can be taken back.** The history tells who has changed what, and one edit, a deletion or a merge included, is undone by its number.
- **Scans go past the model.** An agent asks for a link and sends the file there, or takes it from there. Without a shell it can still look at a scan from the tree, in full or closer at a part of it.

## Tools

| Tool | What it does |
|---|---|
| `search_tree` | Finds records of any kind by words |
| `get_person` | A person with events, sources, relatives, notes and files |
| `get_family` | A family with parents, children and events |
| `get_record` | An event, a place, a source, a citation, a repository, a note or a media file, and what uses it |
| `view_media` | Shows the agent a scan, a photo or a page of a PDF: as it is, only a part of it, or scaled down. Works without a shell |
| `create_download_link` | Gives the original of any file, audio and video too, to an agent with a shell or to you in a browser. A link works once, for 15 minutes |
| `create_person`, `edit_person` | A person, at once with events and parents |
| `add_name`, `delete_name` | Other names of a person, such as the married one |
| `create_family`, `edit_family`, `add_to_family`, `remove_from_family` | A family and who is in it |
| `add_event`, `edit_event` | An event of a person or a family |
| `create_place`, `edit_place` | A place and the larger places around it, which may depend on the time |
| `create_repository`, `edit_repository`, `create_source`, `edit_source`, `create_citation`, `edit_citation` | Where a fact comes from |
| `add_note`, `edit_note` | Notes |
| `attach`, `detach` | Hangs citations, notes, files and events that are already in the tree on a record |
| `set_attribute`, `add_link`, `delete_link` | Attributes and links to web pages |
| `create_upload_link`, `edit_media` | Scans, photos, PDF, audio and video up to 200 MB. A link works once, for 15 minutes |
| `delete_records` | Deletes records. Refuses if others link to them, unless told to delete the links too |
| `find_duplicates`, `merge_records` | People who may be in the tree twice, and putting two records of any kind together |
| `get_history`, `undo_edit` | What has changed in the tree or in one record, and taking one edit back |

An edit is not undone if its records have changed since: undo the later ones first. Imports and other edits of more than 200 records can be undone only in Gramps Web. Gramps Web keeps the file of a deleted media record on its disk.

Before a deletion, an undo or a merge of families the server checks the links between records, but Gramps Web cannot check them again in the same transaction. What somebody else links or changes at that very moment is not noticed. `get_history` shows it, and `undo_edit` takes the deletion, the undo or the merge back.

An edit is refused if somebody else has changed the record at the same moment. What the server does not show, such as tags, addresses or the privacy mark, stays as it was.

## Settings

| Variable | |
|---|---|
| `APP_GRAMPS_URL` | Address of your Gramps Web, e.g. `https://gramps.example.com` |
| `APP_PUBLIC_URL` | Address of this server as browsers and agents see it, without `/mcp` |
| `APP_SECRET` | At least 24 random characters, e.g. from `openssl rand -base64 32`. Encrypts the database |
| `APP_DATA_DIR` | Folder for the database, `./data` by default |
| `APP_CARDS` | `false` turns off the cards that show what an edit has changed. `true` by default |

The password goes to your Gramps Web and is not stored. The server keeps the token that Gramps Web gives in return, in an encrypted database. If you change your Gramps Web password, the token stops working and the agent asks you to sign in again.

If you change `APP_SECRET`, the server starts with an empty database and everybody has to connect again.

## Running

The server needs Gramps Web API 3.27 or newer.

### Locally

You need JDK 25.

```sh
export APP_GRAMPS_URL=https://gramps.example.com
export APP_PUBLIC_URL=http://localhost:8080
export APP_SECRET=...
./gradlew bootRun
```

### Docker

Images for amd64 and arm64 are published to `ghcr.io/nixel2007/gramps-mcp`. `latest` follows `main`, and every commit there also has a tag with its hash.

```sh
docker run -p 8080:8080 --user root -v gramps-mcp:/data -e APP_DATA_DIR=/data \
  -e APP_GRAMPS_URL -e APP_PUBLIC_URL -e APP_SECRET \
  ghcr.io/nixel2007/gramps-mcp:latest
```

`--user root` is needed because Docker creates a new volume for root. Leave the container at least 1 GB of memory. For access from outside, put the server behind HTTPS.

### Railway

[`.railway/railway.ts`](.railway/railway.ts) describes the project as [infrastructure as code](https://docs.railway.com/infrastructure-as-code), without secrets and project IDs. Railway does not read it when it deploys, so changes are applied with the [CLI](https://docs.railway.com/cli):

```sh
npm install --no-save railway
npx railway login
npx railway link
npx railway config plan
npx railway config apply
```

After the first `apply`, generate a public domain for the service and set `APP_GRAMPS_URL` and `APP_SECRET` in the dashboard. Later, read the plan before you apply it: it must not delete or replace the volume, because the database is there.

Run a single replica: the database is a file, and only one process can open it.

## Connecting

Add the server to your agent with the address `<APP_PUBLIC_URL>/mcp`:

- **claude.ai:** add a custom connector and leave the client ID and the secret empty.
- **Claude Code:** run the command below, then sign in through `/mcp`.

```sh
claude mcp add --transport http --scope user gramps <APP_PUBLIC_URL>/mcp
```

The agent has to support Client ID Metadata Documents.

## Development

Java 25, Spring Boot 4, Spring AI, Spring Authorization Server with [mcp-security](https://github.com/spring-ai-community/mcp-security), H2.

```sh
./gradlew build
```

`LiveGrampsTests` and the tests of the editing tools work with a real Gramps Web, which [Testcontainers](https://java.testcontainers.org) starts in Docker. The image takes about 3 GB. Without Docker these tests are skipped.

## License

[MIT](LICENSE)

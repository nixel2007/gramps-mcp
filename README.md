# Gramps MCP

A remote [MCP](https://modelcontextprotocol.io) server for [Gramps Web](https://www.grampsweb.org). It lets Claude and other agents work with your family tree under your own Gramps Web account.

- **Sign-in is built in.** People sign in with their Gramps Web user name and password on a page of this server, and agents connect through OAuth. No proxy is needed in front of it. Everyone works with the rights of their own account.
- **Records have names.** A record is always its Gramps ID together with its name, `I0044 Lewis Garner`, in answers and in arguments. If the name does not fit the ID, the call is refused.

The server can only read the tree so far. Editing and uploading scans come next.

## Tools

| Tool | What it does |
|---|---|
| `search_tree` | Finds records of any kind by words |
| `get_person` | A person with events, sources, relatives, notes and files |
| `get_family` | A family with parents, children and events |
| `get_record` | An event, a place, a source, a citation, a repository, a note or a media file, and what uses it |

## Settings

| Variable | |
|---|---|
| `APP_GRAMPS_URL` | Address of your Gramps Web, e.g. `https://gramps.example.com` |
| `APP_PUBLIC_URL` | Address of this server as browsers and agents see it, without `/mcp` |
| `APP_SECRET` | At least 24 random characters, e.g. from `openssl rand -base64 32`. Encrypts the database |
| `APP_DATA_DIR` | Folder for the database, `./data` by default |

The password goes to your Gramps Web and is not stored. The server keeps the token that Gramps Web gives in return, in an encrypted database. If you change your Gramps Web password, the token stops working and the agent asks you to sign in again.

If you change `APP_SECRET`, the server starts with an empty database and everybody has to connect again.

## Running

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

`LiveGrampsTests` read a real Gramps Web and are skipped without one. To run them, you need Docker:

```sh
./scripts/start-test-gramps.sh
TEST_GRAMPS_URL=http://localhost:5555 ./gradlew build
```

## License

[MIT](LICENSE)

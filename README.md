# <img src="client/public/favicon.svg" width="28" alt=""> SJM Reviewer

SJM Reviewer helps instructors assess systems thinking in the Systemic Journey Maps of students, made in teams or
alone. The instructor adds the maps, a language model rates each map on four criteria (Coverage, Connections, Change
over time and Trade-offs) with a level from 0 to 3 and quotes the cells it relies on, and the instructor reviews every
level: keeps it or sets another one, adds a note, and edits the feedback for the students. The feedback can be copied
for each map, and all levels can be exported to Excel.

The tool comes from the bachelor's thesis "LLM-Based Assessment of Systems Thinking in Sustainability Education
Artifacts" at the Technical University of Munich. It uses the scoring of that thesis unchanged: the prompts, the code
and the settings that the thesis evaluated.

Everything runs on your own computer. Maps and reviews stay there, and only the text of a map goes to the model
server for a check: to Logos, the model server of the TUM, or to LM Studio on the same computer.

## What you need

- [Docker Desktop](https://www.docker.com/products/docker-desktop/). The start and stop files below are for macOS; on
  other systems, use the commands next to them.
- A model, one of these two:
  - **Logos** with an API key and the model `openai/gpt-oss-120b`, in the TUM network or with the TUM VPN. A map
    takes about six minutes.
  - **LM Studio** with `openai/gpt-oss-20b` on your own computer. It needs a computer with at least 16 GB of memory,
    and it is slow: a map takes about half an hour.

## Start and stop

Download this repository (on GitHub: Code, then Download ZIP) and unzip it, or clone it with git.

- Double-click **Start SJM Reviewer.command**. It starts Docker Desktop if needed and opens SJM Reviewer in the
  browser at http://localhost:8080. The first start builds the app and takes a few minutes.
- Double-click **Stop SJM Reviewer.command** to stop it. The maps and reviews are kept for the next start.
- Start and Stop also back up the maps and reviews (see [Where the data is](#where-the-data-is)). After Docker
  Desktop was reset or installed again, double-click **Restore SJM Reviewer.command** to put the newest backup back.

The same in a terminal, in this folder: `docker compose up -d --build` and `docker compose down`, without the backups.

If macOS refuses to open a downloaded `.command` file, open System Settings, then Privacy & Security, and click Open
Anyway. To use SJM Reviewer like an app with its own window and an icon in the Dock, open it in Safari and choose
File, then Add to Dock.

## Choose the model

Open Settings with the gear at the top right.

- **Logos:** choose Logos, paste the key, and choose `openai/gpt-oss-120b`. The key is tried before it is saved. It
  stays on this computer, is only ever sent to Logos, and is not shown again.
- **LM Studio:** download `openai/gpt-oss-20b` in LM Studio, load it, and start its local server. Then choose LM Studio
  in Settings.

With Logos, three checks can run at the same time: start SJM Reviewer with
`APP_MAX_PARALLEL=3 docker compose up -d --build`. Calls that the rate limit of Logos refuses wait and are sent again.

## Review maps

1. **Add maps.** Export the table of each map from FigJam as CSV (select the table, right-click, Export selection,
   CSV), or use Excel files with the same layout. Give the maps a source, for example the course, and confirm. A map
   is named after the team name in the file, or after the file when it has none. The name can be changed in the
   preview, and later with Rename this map in the map's menu (⋯). A file becomes a new version of the map with the
   same source and name.
2. **Wait for the checks.** They run in the background, one criterion after the other. Each criterion is rated three
   times, and the majority counts. When the runs disagree, the level is marked as unsure.
3. **Review.** For each criterion, the panel shows the level of the model, its reason, and the quoted cells, which are
   marked on the map. Keep the level or click another one, add a note, and edit the feedback for the students.
4. **Copy or export.** Copy feedback gives the feedback of all four criteria in the words of the students, without
   levels. Export gives an Excel file with the levels of the model and the reviewer for every map.

## Where the data is

SJM Reviewer answers only on this computer and has no login. Its data stays in two Docker volumes:
`sjm-reviewer_db` holds the database (maps, versions, levels, evidence and reviews), and `sjm-reviewer_data` holds the
uploaded files, the converted maps, the finished model calls, the model settings with the key, and a log. Stopping and
restarting keeps both. Docker keeps them on its own virtual disk, so resetting or uninstalling Docker Desktop deletes
them, and so does `docker compose down -v`. Deleting a map in the app deletes its versions, files and reviews.

**Backups.** Start and Stop copy both into the folder **SJM Reviewer backups** in your home folder, outside of Docker:
the database as `database.sql.gz` and the maps with the chosen model as `files.tar.gz`, in one folder per backup.
The key of the model is not in the backups. A backup is only made when there are maps and something changed since
the last one, and the 10 newest are kept. Restore SJM Reviewer.command puts the newest backup back, after asking and
after backing up the current maps. To put an older one back, run `scripts/restore.sh` with its folder, for example
`scripts/restore.sh ~/"SJM Reviewer backups/2026-11-18_15-30-12"`. A deleted map stays in older backups until they
are replaced, so delete those backups too if a map has to be gone for good. The backups contain the text of students:
keep the folder on this computer, out of folders that a cloud service syncs.

## How it is built

| Folder | Content |
|---|---|
| `client/` | The web client: React 19, Vite, Tailwind CSS, Radix UI and TanStack Query |
| `server/` | The server: Spring Boot 4.1 on Java 25, with PostgreSQL and Liquibase |
| `bridge/` | The scoring bridge in Python: imports maps, runs the checks, writes the export |
| `scoring/` | The frozen scoring of the thesis (version v8) |
| `api/` | The API contract (`openapi.yaml`), from which the client code is generated |
| `dev/` | The setup for working on the app |
| `scripts/` | Backup and restore, and what the three `.command` files share |

The server starts the bridge as a separate process for each task. The bridge imports the scoring code that the thesis
evaluated, so SJM Reviewer scores exactly like the evaluation: replaying the 104 stored model answers of the
evaluation through the bridge gives the same 104 levels. Docker runs the app and its database in two containers, and
the model runs outside Docker.

## Development

Needs Java 25, Node 24, Docker, and a Python environment for the bridge:

```bash
python3 -m venv .venv && .venv/bin/pip install -r bridge/requirements.txt
dev/run.sh    # PostgreSQL in Docker, the server on :8080, the client with live reload on :5173
```

After a change to `api/openapi.yaml`, run `npm run generate:api` in `client/`, change
`server/src/main/java/de/tum/cit/aet/sjmreviewer/dto/ApiModels.java` to match, and run `python api/check_records.py`.

## Tests

| What | Command |
|---|---|
| Server: format and all tests (PostgreSQL in Docker, a stand-in bridge, no model) | `cd server && ./gradlew spotlessCheck test` |
| Client: type check and build | `cd client && npm run build` |
| The server's records match the API contract | `python api/check_records.py` |
| The FigJam template is read as expected | `python bridge/tests/test_template.py` |
| Refused model calls are sent again, finished calls are kept | `python bridge/tests/test_model_calls.py` |
| The bridge gives the evaluated level for all 104 stored answers | `python bridge/tests/test_replay.py` |
| Imported maps give the model the same text and the same levels | `python bridge/tests/test_map_import.py` |
| Reasons and evidence match each level; the Excel export | `python bridge/tests/test_reasons.py` |
| `scoring/` matches the evaluated code | `python bridge/tests/test_frozen_copy.py` |

The last four need the evaluation folder of the thesis (`EVALUATION_DIR`, by default `~/prompting`) with the maps of
the students, so they run only on the computer that holds it. GitHub Actions runs the others
(`.github/workflows/checks.yml`).

## Student data

Maps, exports, the database and the logs contain the text of students. They are never committed or shared: the
`.gitignore` and `.dockerignore` files keep maps, exports, data folders and logs out of git and out of the image.
Tests use only made-up maps and two exports of the empty FigJam template.

## License

[MIT](LICENSE)

# Release process of the Java SDK

What happens to a commit merged to `develop` of `cumulocity-clients-java-internal`, in what order,
what each phase produces, and how a release reaches the public
[cumulocity-clients-java](https://github.com/Cumulocity-IoT/cumulocity-clients-java) repository.

The release runs in four Jenkins jobs and two GitHub Actions workflows:

| entry point | what it is |
| --- | --- |
| [`java-sdk-build`](https://jenkinsv2.dev.c8y.io/job/java-sdk-build/) | branch build on every merge |
| [`java-sdk-release-trigger`](https://jenkinsv2.dev.c8y.io/job/java-sdk-release-trigger/) | decides every 2h whether a release cycle runs |
| [`java-sdk-release`](https://jenkinsv2.dev.c8y.io/job/java-sdk-release/) | the release job: builds, publishes and tags |
| [`Postmerge`](https://github.com/Cumulocity-IoT/cumulocity-clients-java-internal/actions/workflows/postmerge.yaml) | compliance and the build descriptor |
| [`Update Jira Fix Versions`](https://github.com/Cumulocity-IoT/cumulocity-clients-java-internal/actions/workflows/update-jira-fix-versions.yaml) | sets the Jira fix version on the released tickets |
| [`java-sdk-publish-artifacts`](https://jenkinsv2.dev.c8y.io/job/java-sdk-publish-artifacts/) | syncs the public repository and publishes binaries once staging approves the release |

Pull requests are validated by [`java-sdk-pre-merge`](https://jenkinsv2.dev.c8y.io/job/java-sdk-pre-merge/)
([`.jenkins/github/pre-merge.jenkinsfile`](../.jenkins/github/pre-merge.jenkinsfile)) and the
[`pre-merge`](workflows/premerge.yaml) workflow; neither is part of the release and both are out of scope here.

The Jenkins jobs are defined in
[`c8y-jenkins-jobs/jobs/java_sdk`](https://github.com/Cumulocity-IoT/c8y-jenkins-jobs/tree/master/jobs/java_sdk).
The pipeline behind each job is linked in the section that describes it.

## Overview

```mermaid
flowchart LR
    merge["merge to develop"] --> branch_build["java-sdk-build<br/>(-SNAPSHOT artifacts)"]
    merge --> trigger["java-sdk-release-trigger<br/>(cron, every 2h)"]
    trigger -->|"nothing changed"| skip["POST-MERGE CYCLE SKIPPED"]
    trigger -->|"changes found"| release["java-sdk-release"]
    release --> artifacts["Maven artifacts,<br/>staging-resources files"]
    release --> tags["tags pushed:<br/>clients-java- / sdk- / c8y-examples-"]
    tags --> gha["Actions: Postmerge"]
    tags --> jira["Actions: Update Jira Fix Versions"]
    gha --> descriptor["build descriptor committed to<br/>c8y-iot-build-pipeline<br/>CD/PostMerge-java-sdk-Ready"]
    descriptor --> staging["staging pipeline"]
    staging --> approved["PR to CD/Staging-Approved"]
    approved --> publish["java-sdk-publish-artifacts"]
    publish --> public["cumulocity-clients-java<br/>(public GitHub)"]
    publish --> resources["resources.cumulocity.com<br/>Maven repository + javadoc"]
```

| phase | started by | result |
| --- | --- | --- |
| `java-sdk-build` (branch build) | merge to `develop` or `release/y*` | `-SNAPSHOT` Maven artifacts, test feedback |
| `java-sdk-release-trigger` | Jenkins cron, every 2h | starts the release, or skips the cycle |
| `java-sdk-release` | `java-sdk-release-trigger` | artifacts, tags, version commits (below) |
| tag `clients-java-<version>` pushed | end of `java-sdk-release` | starts the GitHub Actions part |
| `Postmerge` workflow | that tag | compliance published, build descriptor committed |
| staging | the platform CD pipeline in `c8y-iot-build-pipeline` | a PR into `CD/Staging-Approved` |
| `java-sdk-publish-artifacts` | that PR | public repository synced, binaries on `resources.cumulocity.com` |

The first five phases are the **internal release**: they run for every cycle with changes. The last
phase is the **public release**: it runs only when a staging cycle containing the SDK version is
approved, so the public repository always trails the internal one.

## Branch build

[`java-sdk-build`](https://jenkinsv2.dev.c8y.io/job/java-sdk-build/) is a multibranch job for
`develop` and `release/y*`, defined by [`.jenkins/github/Jenkinsfile`](../.jenkins/github/Jenkinsfile).
It checks out the matching branch of [cumulocity-sdk](https://github.com/Cumulocity-IoT/cumulocity-sdk)
and runs `.jenkins/scripts/mvn.sh deploy`, which builds, tests and deploys the current `-SNAPSHOT`
version of this repository, `microservice`, `lpwan-backend` and `cumulocity-sdk`. It does not tag,
commit or release anything.

## Trigger

[`java-sdk-release-trigger`](https://jenkinsv2.dev.c8y.io/job/java-sdk-release-trigger/), defined
by [`pipelines/java-sdk-trigger.Jenkinsfile`](https://github.com/Cumulocity-IoT/cumulocity-ci-cd/blob/develop/pipelines/java-sdk-trigger.Jenkinsfile)
in `cumulocity-ci-cd`, runs on cron `0 */2 * * *`, one build at a time. It is a multibranch job over
the `cumulocity-ci-cd` branches `develop` and `release/yYYYY`; each branch of the job watches the
branch of the same name in the source repositories. It counts commits authored by anyone but Jenkins
since the start of the previous run in
[cumulocity-clients-java-internal](https://github.com/Cumulocity-IoT/cumulocity-clients-java-internal),
[cumulocity-sdk](https://github.com/Cumulocity-IoT/cumulocity-sdk) and
[cumulocity-examples](https://github.com/Cumulocity-IoT/cumulocity-examples).
Zero commits: the build ends as `POST-MERGE CYCLE SKIPPED`. Otherwise it starts
`java-sdk-release/<branch>`. Trigger failures are reported to Google Chat.

Repositories that a release changes:

| repository | watched by the trigger | changed by the release |
| --- | --- | --- |
| cumulocity-clients-java-internal | yes | version commits, tag `clients-java-<v>`, branch `release/r<v>` |
| cumulocity-sdk | yes | version commits, tag `sdk-<v>`, branch `release/r<v>` |
| cumulocity-examples | yes | version commits, tag `c8y-examples-<v>`, branch `release/r<v>` |
| c8y-iot-build-pipeline | no | build descriptor commit, made by GitHub Actions |
| cumulocity-clients-java (public) | no | branch and tag, pushed later by `java-sdk-publish-artifacts` |

Because all three repositories are watched, a release can contain no new commit of this repository:
a change in `cumulocity-sdk` or `cumulocity-examples` alone releases a new SDK version too.

## Version numbers

`<revision>` in the root `pom.xml` is the only input. On `develop` the format is
`<year>.<counter>.0`, where the counter increments once per release; it is not a date. Maintenance
branches (`release/y<year>`) use `<year>.0.<patch>` and bump the patch instead; they run the same
pipeline, see [Maintenance lines](#maintenance-lines).

Each release on `develop` leaves in git, in each of the three repositories:

- a `chore(release): updated release version to <v>` commit, tagged `clients-java-<v>`, `sdk-<v>` or
  `c8y-examples-<v>`;
- a `release/r<v>` branch from that tag, with a `chore(release): updated hotfix version to <v+0.0.1>`
  commit that sets `<v+0.0.1>-SNAPSHOT`;
- a `chore(release): updated development version to <v+0.1.0>` commit on `develop`, which sets
  `<v+0.1.0>-SNAPSHOT`.

For example, release `2026.64.0` left `2eff837df chore(release): updated release version to 2026.64.0`
(tagged `clients-java-2026.64.0`), branch `release/r2026.64.0` at `2026.64.1-SNAPSHOT`, and
`e2f950be1 chore(release): updated development version to 2026.65.0` on `develop`.

The version is written by [`.jenkins/scripts/update_version.sh`](../.jenkins/scripts/update_version.sh),
which sets the `revision` and `changelist` properties in every `pom.xml`.

## What the release job publishes

[`java-sdk-release`](https://jenkinsv2.dev.c8y.io/job/java-sdk-release/) is defined by
[`pipelines/java-sdk-release.jenkinsfile`](https://github.com/Cumulocity-IoT/cumulocity-ci-cd/blob/develop/pipelines/java-sdk-release.jenkinsfile).
It clones the three repositories (with `cumulocity-sdk` moved inside this one), commits the release
version, then runs these stages, each calling a script from [`.jenkins/scripts`](../.jenkins/scripts):

| stage | script | what it does |
| --- | --- | --- |
| Build sdk / Build examples | `compile.sh` | `install -DskipTests` |
| Java Unit tests | `test.sh` | unit tests of the SDK and the examples, retried once |
| Build Java artifacts | `build_artifacts.sh` | javadoc jars and the `cumulocity-sdk/maven-repository` tarball |
| Publish Java Artifacts | `publish_artifacts.sh release\|hotfix` | Maven deploy and the upload to staging-resources (below) |
| Publish snapshots | `compile.sh`, `publish_artifacts.sh` | Maven deploy of the next `-SNAPSHOT` version |
| version update | (inline) | tags, `release/r<v>` branch, development version commit, push |

Per source repository it publishes:

**cumulocity-clients-java-internal** (with `microservice`, `lpwan-backend` and `cumulocity-sdk`)

- Maven artifacts of the release version and of the next `-SNAPSHOT` version, deployed to the
  repository configured in the Jenkins `maven-settings` credential.
- Files in `staging-resources.cumulocity.com:/var/www/staging-resources/sag/java-sdk/<v>/`:
  `version.txt`, `maven-repository-<v>.tar.gz`, `java-client-<v>-javadoc.jar`,
  `microservice-dependencies-<v>-javadoc.jar` and `lpwan-backend-<v>-javadoc.jar`. These are the
  inputs of the public release and the artifacts listed in the build descriptor.

**cumulocity-examples**

- Maven artifacts of the release version, and the `snmp-mib-parser-<v>.zip` microservice package
  referenced by the build descriptor under `kubernetes-images/`.

Finally the job pushes the tags, which is the handover to GitHub Actions. The `update product version`
stage only archives `java-sdk.json` (the commits of the three repositories); it does not touch the
build descriptor.

> **A failure is not retried automatically.** The job catches the exception, marks the build
> `FAILURE` and stops; there is no Jira ticket and no notification from the release job itself. If
> it failed *after* `Publish Java Artifacts`, the release version is already deployed and most
> likely cannot be deployed again. Bump `<revision>` on the branch to the next version and let the
> next cycle release it, instead of rerunning with the same version.

> Jenkins neither waits for nor reports on the GitHub Actions part. A green Jenkins run does not
> mean the release reached the build descriptor; the descriptor commit does.

## What the GitHub Actions part does

```mermaid
flowchart TD
    tag["tag clients-java-VERSION"]
    compliance["Compliance<br/>SBOM, licensing check, release SBOM<br/>build-id = version"]
    descriptor["Build-descriptor-update<br/>products/java-sdk on<br/>LINE/PostMerge-java-sdk-Ready"]
    chat["Notify-Via-Google-Chat<br/>(only on failure)"]
    jira["Update Jira Fix Versions<br/>(separate workflow)"]

    tag --> compliance --> descriptor --> chat
    tag --> jira
```

[`Postmerge`](workflows/postmerge.yaml) runs on every pushed tag matching `clients-java-20**`:

1. `Compliance` calls [`compliance.yaml`](workflows/compliance.yaml) with `is-release: true`. It
   builds the CycloneDX SBOM `target/java-sdk-bom.json` (Maven profiles `ci,compliance`), uploads it
   to TPSafe as component `java-sdk` with build id `<v>`, runs the third-party licensing check,
   publishes the release SBOM and the compliance export for iData product `CYJ`. Pre-merge runs of
   the same workflow use build id `<v>-build<date>-<sha>` and skip the publishing steps.
2. `Build-descriptor-update` calls [`update-build-descriptor.yaml`](workflows/update-build-descriptor.yaml),
   which uses `c8y-manticore-actions/update-component-descriptor@v1` to render
   [`build-descriptor/java-sdk.json.j2`](../build-descriptor/java-sdk.json.j2) into `products/java-sdk`
   and commit it to [c8y-iot-build-pipeline](https://github.com/Cumulocity-IoT/c8y-iot-build-pipeline)
   on branch `<line>/PostMerge-java-sdk-Ready`, as `Update version in java-sdk to <v>`.
   **That descriptor commit is the end of the internal release** and the input to the staging pipeline.
3. `Notify-Via-Google-Chat` posts to Google Chat when an earlier job failed.

The release line is hard-coded in `postmerge.yaml` on each branch: `CD` on `develop`, the year on
`release/y<year>` (`2026` on `release/y2026`, `2025` on `release/y2025`). The workflow can also be
started manually (`workflow_dispatch`); it then releases whatever version the checked-out branch has.

[`Update Jira Fix Versions`](workflows/update-jira-fix-versions.yaml) runs on the same tag, independent
of `Postmerge`. It collects the Jira tickets from the commits between the previous and the current
`clients-java-` tag and adds the derived fix version to each of them.

### The build descriptor

```json
{
  "name": "java-sdk",
  "version": "2026.64.0",
  "skipRC": true,
  "artifacts": [
    { "name": "maven-repository", "location": "sag/java-sdk/2026.64.0/maven-repository-2026.64.0.tar.gz", "type": "non-deployable" },
    { "name": "java-sdk-javadoc", "location": "sag/java-sdk/2026.64.0/java-client-2026.64.0-javadoc.jar", "type": "non-deployable" },
    { "name": "microservice-sdk-javadoc", "location": "sag/java-sdk/2026.64.0/microservice-dependencies-2026.64.0-javadoc.jar", "type": "non-deployable" },
    { "name": "lpwan-backend-javadoc", "location": "sag/java-sdk/2026.64.0/lpwan-backend-2026.64.0-javadoc.jar", "type": "non-deployable" },
    { "name": "snmp-mib-parser", "location": "kubernetes-images/snmp-mib-parser-2026.64.0.zip", "type": "archive-microservice" }
  ]
}
```

- Every entry carries the SDK version of this release; unlike core, there is no second version family.
- The four `non-deployable` artifacts are the staging-resources files uploaded by the release job.
  Staging does not deploy them; they are carried along so the public release can find them by version.
- `skipRC: true` keeps the SDK out of the release candidate publication.

## Synchronization to the public repository

The public [cumulocity-clients-java](https://github.com/Cumulocity-IoT/cumulocity-clients-java)
repository is a mirror of this repository that only moves forward to **approved** releases. It is
updated by [`java-sdk-publish-artifacts`](https://jenkinsv2.dev.c8y.io/job/java-sdk-publish-artifacts/),
defined by [`pipelines/java-sdk-publish-artifacts.Jenkinsfile`](https://github.com/Cumulocity-IoT/cumulocity-ci-cd/blob/develop/pipelines/java-sdk-publish-artifacts.Jenkinsfile).
Nobody pushes to the public repository by hand.

```mermaid
flowchart LR
    pr["PR in c8y-iot-build-pipeline<br/>into LINE/Staging-Approved"] --> version["read products/java-sdk<br/>on the PR source branch"]
    version --> clone["clone internal repo<br/>at tag clients-java-VERSION"]
    clone --> push["push HEAD to develop or release/yLINE<br/>and the tag, to cumulocity-clients-java"]
    push --> unpack["unpack_artifacts.sh<br/>staging-resources → resources"]
```

**Trigger.** The job polls [c8y-iot-build-pipeline](https://github.com/Cumulocity-IoT/c8y-iot-build-pipeline)
every 2 minutes for pull requests opened by the pipeline bots (`cicd-pipeline-runner`, `github-actions`,
`Cumulocity-Jenkins`) that target:

| release line | target branch | public branch |
| --- | --- | --- |
| CD | `CD/Staging-Approved` | `develop` |
| 2026, 2025, ... | `<year>/Staging-Approved` | `release/y<year>` |
| 2024 | `2024/ReleaseCandidates-Published-Notification` (`2024/Staging-Approved` is excluded) | `release/y2024` |

Every approved staging cycle starts the job, whether or not the SDK changed in it. Republishing a
version that is already public is a no-op for the branch and the tag.

**Version and branch.** The version is the `version` of `products/java-sdk` on the PR source branch
(`GetVersionFromSourceBranch` from `c8y-jenkins-common-steps`, with a fallback to `products/cumulocity`
for release lines that predate the separate SDK component). The public branch follows from the release
line (`pipelineReleaseBranchForLine`): `CD/*` maps to `develop`, `<year>/*` to `release/y<year>`.

**Sources.** The job clones this repository at tag `clients-java-<v>` and pushes:

- `HEAD` of the tag to the public branch. The push is a plain, non-forced push, so the public branch
  ends at the **release commit** (`chore(release): updated release version to <v>`), not at the
  development version commit that follows it internally.
- the tag `clients-java-<v>`.

Not synced: `cumulocity-sdk` and `cumulocity-examples`, the `release/r<v>` branches, and any commit
after the release tag. The public repository carries the full history of this one, including
`.jenkins/` and `.github/`.

**Binaries.** [`.jenkins/scripts/unpack_artifacts.sh`](../.jenkins/scripts/unpack_artifacts.sh)
copies the files the release job left in `staging-resources/sag/java-sdk/<v>/` over SSH into the
public resources server:

- `maven-repository-<v>.tar.gz` unpacked into `/resources/maven/repository` (`com` and `c8y`,
  existing files are kept): the public Maven repository at `resources.cumulocity.com`;
- the three javadoc jars unpacked into `/resources/documentation/{javasdk,microservicesdk,lpwan-backend}/<v>`;
- for the CD line only (`release`), the `current` symlink of each javadoc set is moved to `<v>`.
  Maintenance lines (`hotfix`) publish their javadoc without moving `current`.

> The branch push is not forced. If someone commits directly to the public repository, the next
> sync fails on a non-fast-forward push until that commit is removed or merged back into the
> internal repository.

> The sync depends on the staging-resources files of the release. If they are missing (the release
> job failed before `Publish Java Artifacts`, or they were cleaned up), the source push succeeds and
> the binaries step fails.

### Checking the sync state

Compare the newest release tag of a line with the public repository:

```bash
git ls-remote https://github.com/Cumulocity-IoT/cumulocity-clients-java develop release/y2026 'refs/tags/clients-java-2026.*'
git tag --list 'clients-java-2026.*' --sort=-v:refname | head -3
```

A tag that exists internally but not publicly was released but not yet approved in staging. On
2026-12-08, for example, `clients-java-2025.0.20` existed only internally while the public
`release/y2025` was still at `2025.0.19`, and the public `develop` was at `2eff837df`, the release
commit of `2026.64.0`.

## Maintenance lines

`release/y<year>` branches run the same jobs as `develop`, with these differences:

| | `develop` | `release/y<year>` |
| --- | --- | --- |
| version | `<year>.<counter>.0` | `<year>.0.<patch>` |
| next development version | counter + 1 | patch + 1 |
| `release/r<v>` branch | created | not created |
| descriptor branch | `CD/PostMerge-java-sdk-Ready` | `<year>/PostMerge-java-sdk-Ready` |
| approval branch | `CD/Staging-Approved` | `<year>/Staging-Approved` (2024: RC publication) |
| public branch | `develop` | `release/y<year>` |
| javadoc `current` symlink | moved | not moved |

Fixes reach a maintenance line through the `auto-backport` label (see
[`auto-backport.yml`](workflows/auto-backport.yml)) or a manual backport PR; from then on the line
releases on its own trigger cycle.

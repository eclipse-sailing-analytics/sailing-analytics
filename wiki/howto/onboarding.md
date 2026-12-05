# Onboarding — Eclipse Azimuth Sailing Analytics

## Table of Contents

- [Accounts](#accounts)
  - [Git / GitHub](#git--github)
  - [Issues](#issues)
  - [Wiki](#wiki)
  - [Jenkins](#jenkins)
- [Installations](#installations)
  - [1. Eclipse IDE](#1-eclipse-ide)
  - [2. JDK 1.8 (Java SE 8)](#2-jdk-18-java-se-8)
  - [3. Git](#3-git)
  - [4. MongoDB](#4-mongodb)
  - [5. RabbitMQ](#5-rabbitmq)
  - [6. Forked GWT SDK](#6-forked-gwt-sdk)
  - [7. Chrome or Firefox](#7-chrome-or-firefox)
- [Git Repository Setup](#git-repository-setup)
- [Tuning the Eclipse Installation](#tuning-the-eclipse-installation)
  - [Plugin Installation](#plugin-installation)
  - [Import Preferences](#import-preferences)
  - [Required Settings](#required-settings)
  - [Launch Configuration Variables](#launch-configuration-variables)
- [Build and Run](#build-and-run)
  - [1. Import Projects](#1-import-projects)
  - [2. Set the Target Platform](#2-set-the-target-platform)
  - [3. Clean Build](#3-clean-build)
  - [4. One-Time SDM Warm-Up](#4-one-time-sdm-warm-up)
  - [5. Run the Application](#5-run-the-application)
  - [6. Open the AdminConsole](#6-open-the-adminconsole)
  - [7. Load a Test Event](#7-load-a-test-event)
  - [8. SAP JVM Profiler](#8-sap-jvm-profiler)
  - [9. Debugging with Breakpoints](#9-debugging-with-breakpoints)
- [Optional](#optional)
  - [Other Useful Tools](#other-useful-tools)
  - [Full Maven Build](#full-maven-build)
  - [Android App Development](#android-app-development)
  - [Tests Requiring API Secrets](#tests-requiring-api-secrets)
- [Troubleshooting](#troubleshooting)
  - [App Does Not Load After Starting](#app-does-not-load-after-starting)
  - [Port Already in Use](#port-already-in-use)
  - [Target Platform Reload Issues](#target-platform-reload-issues)
  - [Java on ARM Based Mac Troubleshooting](#java-on-arm-based-mac-troubleshooting)
  - [Git Line Ending Issues](#git-line-ending-issues)
  - [Enable Missing Git Integration (IntelliJ / Android Studio)](#enable-missing-git-integration-intellij--android-studio)
- [Committer Workflows](#committer-workflows)
  - [Create a Jenkins Job](#create-a-jenkins-job)
  - [Development Environment](#development-environment)
  - [Hints for Eclipse Azimuth Sailing Analytics Committers](#hints-for-eclipse-azimuth-sailing-analytics-committers)
- [Further Reading](#further-reading)

---

This document describes the development setup for a new team member. Work through it top to bottom.

---

## Accounts

### Git / GitHub

The primary (upstream) repository is at [eclipse-sailing-analytics/sailing-analytics](https://github.com/eclipse-sailing-analytics/sailing-analytics). This is where day-to-day development happens — clone from here and work here by default.

- Clone using: `git@github.com:eclipse-sailing-analytics/sailing-analytics.git`
- To gain write access, become a committer on the [Eclipse Azimuth Sailing Analytics project](https://projects.eclipse.org/projects/technology.sailing-analytics)
- If you are an SAP employee, you also need to become a member of the [sailing-analytics-team](https://github.com/orgs/SAP/teams/sailing-analytics-team) in the SAP GitHub organization. For that you need to [link your Github user to the Github SAP organization](https://wiki.one.int.sap/wiki/spaces/ospodocs/pages/2228907903/Self-Service+for+Joining+an+SAP+GitHub+Organization). For this to work, your GitHub account must have your `@sap.com` email address assigned and verified
- To receive developer announcements: on the repository page click **Watch ⇒ Custom ⇒ Discussions ⇒ Apply**

  <img src="/wiki/images/github/GitHubWatch.jpg" style="width: 50%"/>
  <img src="/wiki/images/github/GitHubSubscribe.jpg" style="width: 45%"/>

- There is also a legacy git server at `ssh://trac@sapsailing.com/home/trac/git` — a shadow repository that still powers the wiki at [wiki.sapsailing.com](https://wiki.sapsailing.com). To request access, send your SSH public key to one of the project maintainers
    - Use `ssh-keygen` to generate your key — do **not** use PuTTY (PuTTY keys don't work reliably on Linux)
    - RSA or ED25519 format both work. Example: `ssh-keygen -t ed25519 -b 512 -C "your@email.com"`
    - Use a non-empty passphrase
    - To avoid re-entering the passphrase every time, set up an SSH agent — see the [GitHub guide](https://docs.github.com/en/authentication/connecting-to-github-with-ssh/generating-a-new-ssh-key-and-adding-it-to-the-ssh-agent)

There is also a **downstream** repository at [SAP/sailing-analytics](https://github.com/SAP/sailing-analytics). It is not a GitHub fork in the technical sense, but it contains SAP-specific differences from upstream — mostly branding and naming. Use the downstream repo only when working on those SAP-specific changes; for everything else, use upstream.

> **Important:** Never merge or push the downstream `main` branch into upstream — that would contaminate upstream with SAP specifics. Merging upstream `main` into downstream `main` is fine and should happen regularly, after carefully reviewing the upstream changes. Use the helper script described in [Hints for Eclipse Azimuth Sailing Analytics Committers](#hints-for-eclipse-azimuth-sailing-analytics-committers) to do this safely as a reviewable pull request.

### Issues

- Use the upstream issue tracker at [eclipse-sailing-analytics/sailing-analytics/issues](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues) for all issues by default
- Use [SAP/sailing-analytics/issues](https://github.com/SAP/sailing-analytics/issues) only for issues that specifically refer to the SAP downstream repository and are of no relevance to the upstream

### Wiki

- The wiki is Gollum-based and served from the `wiki/` folder in this repository. We have decided against migrating to GitHub's built-in Wiki pages for now.
- To contribute wiki changes, either push changes to the `wiki/` folder on the `main` branch, or request a Gollum account to edit pages directly through [wiki.sapsailing.com](https://wiki.sapsailing.com). A Gollum account also lets you view non-public pages.
- To request a Gollum account, send a request to Axel Uhl or Simon Marcel Pamies that includes the SHA1 hash of your desired password — generate one at [sha1-online.com](http://www.sha1-online.com/)
- Once the GitHub repository is switched to public, anonymous read-only access will be enabled for all wiki pages

### Jenkins

- Request a Jenkins user from Axel Uhl or Simon Marcel Pamies
- See [Create a Jenkins Job](#create-a-jenkins-job) for setting up a build job for your branch

---

## Installations

### 1. Eclipse IDE

Install **Eclipse IDE for Eclipse Committers, version "2026-09"**:
- Download: [eclipse.org/downloads/packages/release/2026-09/r/eclipse-ide-eclipse-committers](https://www.eclipse.org/downloads/packages/release/2026-09/r/eclipse-ide-eclipse-committers)
- **Mac Apple Silicon:** download the **aarch64** build and use SDKMAN with Amazon Corretto 8 (see step 2 below) — SAPJVM 8 is not available for Apple Silicon
- **Windows:** download the **x86_64** build

### 2. JDK 1.8 (Java SE 8)

You need both **Java 8** and **Java 17**. Java 8 is the main runtime; Java 17 is required by the GWT SDM launch configurations and without it the SDM will fail to start.

**Mac (Apple Silicon):**

SAPJVM 8 is not available for Apple Silicon. Use Amazon Corretto 8 via [SDKMAN!](https://sdkman.io) instead.

- Install SDKMAN and both Java versions:

  > **Apple Silicon prerequisite:** macOS ships with Bash 3.2 which causes the SDKMAN installer to fail immediately. Before running the installer, make sure Homebrew's Bash is on your PATH:
  > ```bash
  > brew install bash
  > echo 'export PATH="/opt/homebrew/bin:$PATH"' >> ~/.zprofile
  > source ~/.zprofile
  > ```

  ```bash
  curl -s "https://get.sdkman.io" | bash   # then restart your shell
  sdk install java 8.0.472-amzn
  sdk install java 17.0.12-amzn
  ```

- Set `JAVA8_HOME` and `JAVA17_HOME` by adding these to your `~/.zshrc`:

  ```bash
  export JAVA8_HOME="$HOME/.sdkman/candidates/java/8.0.472-amzn"
  export JAVA17_HOME="$HOME/.sdkman/candidates/java/17.0.12-amzn"
  ```

- Restart your shell or run `source ~/.zshrc` to apply the changes

**Windows:**

- Download **SAPJVM 8**: go to [tools.eu1.hana.ondemand.com/#cloud](https://tools.eu1.hana.ondemand.com/#cloud), scroll to **SAP JVM**, select Windows, extract the `.zip` to a location of your choice (e.g. `C:\Program Files\Java`)
- Install **Java 17** separately
- Set `JAVA8_HOME` and `JAVA17_HOME` as system environment variables:
  - Search **"environment variables"** in the Windows search bar → click **"Edit the system environment variables"** → click **"Environment Variables..."**
  - Under **System variables**, click **New** and add:
    - `JAVA8_HOME` → path to your SAPJVM 8 folder (e.g. `C:\Program Files\Java\sapjvm_8`)
    - `JAVA17_HOME` → path to your Java 17 folder

### 3. Git

- **Mac:** Git is usually pre-installed. If not: `brew install git` or download from [git-scm.com](https://git-scm.com)
- **Windows:** download [Git for Windows](https://git-for-windows.github.io)

### 4. MongoDB

Install **MongoDB Community Server 6.0 or higher** together with `mongosh`.

**Mac:**
```bash
brew tap mongodb/brew
brew install mongodb-community mongosh
brew services start mongodb-community   # start it as a background service
```

**Windows:**
- Download Community Edition from [mongodb.com](https://www.mongodb.com/) — the installer also offers to install `mongosh`, make sure to include it
- Start MongoDB via the Windows Services panel or run `mongod` manually

### 5. RabbitMQ

**Mac:**
```bash
brew install rabbitmq
brew services start rabbitmq
```

**Windows:**
- Download from [rabbitmq.com](https://www.rabbitmq.com) — the installer will guide you through installing Erlang as well
- If the latest version causes issues on SAP hardware (McAfee may block it), use version 3.6.8: [rabbitmq-server 3.6.8](https://github.com/rabbitmq/rabbitmq-server/releases/tag/rabbitmq_v3_6_8)

### 6. Forked GWT SDK

We use a **custom fork of GWT 2.12.4** — do not use the official GWT releases.

- Download: [gwt-2.12.4.zip](https://github.com/eclipse-sailing-analytics/gwt-forward-serialization-rpc/releases/download/gwt-2.12.4/gwt-2.12.4.zip)
- Extract to a location of your choice:
  - Mac: e.g. `/opt/gwt-2.12.4`
  - Windows: e.g. `C:\Program Files\gwt-2.12.4`
- You will register this with Eclipse in the [Tuning the Eclipse Installation](#tuning-the-eclipse-installation) step

> The official GWT releases at [gwtproject.org](http://www.gwtproject.org/download.html) must not be used — they are missing changes from branch `bug5077` and [GWT pull request 9779](https://github.com/gwtproject/gwt/pull/9779).

### 7. Chrome or Firefox

Install **Chrome** or **Firefox**. **Safari does not work reliably with this project** — do not use it.

---

## Git Repository Setup

First, clone the repository:

```bash
git clone git@github.com:eclipse-sailing-analytics/sailing-analytics.git
cd sailing-analytics
```

Then configure Git inside the cloned folder. The project uses `.gitattributes` to manage line endings — these settings are required:

```bash
git config core.autocrlf false        # required — prevents line ending conflicts
git config user.name "Your Name"
git config user.email your@email.com
```

**Windows only** — enable long path support (some paths in this project are 263 characters, exceeding Windows' 260-character default):
```bash
git config --system core.longpaths true
```

Set up both remotes so you never accidentally mix the Eclipse upstream with the SAP downstream:
```bash
git remote add eclipse git@github.com:eclipse-sailing-analytics/sailing-analytics
git remote add sap git@github.com:SAP/sailing-analytics
git fetch eclipse && git fetch sap
git checkout -b sap-main sap/main
git checkout -b eclipse-main eclipse/main
```

Day-to-day development happens on `eclipse-main`. The `sap-main` branch is only for SAP-specific downstream changes.

Committers synchronizing Eclipse upstream changes into the SAP downstream should also read [Hints for Eclipse Azimuth Sailing Analytics Committers](#hints-for-eclipse-azimuth-sailing-analytics-committers).

---

## Tuning the Eclipse Installation

Eclipse needs several settings changed before it works with this project. Start by installing the required plugins, then import the preferences file — this handles most of it automatically — then apply the remaining steps manually.

### Plugin Installation

The required Eclipse plugins can be installed automatically using the `.p2f` file from the repository.

1. Open Eclipse and select your cloned repository folder as the **workspace**
2. Go to **File ⇒ Import ⇒ Install ⇒ Install Software from File**
3. Click **Browse...** and select `configuration/pluginsForEclipse2026-09.p2f`
4. Select all selectable plugins — if **Lucene** cannot be selected, skip it
5. Click **Next**
6. Select **"Update my installation to be compatible with the items being installed"**, click **Next**
7. Skip Installation Details, accept licence agreements, click **Finish**
8. In the background popup: click **Select All → Trust Selected**
9. Wait for the installation to finish (may take several minutes depending on your connection)
10. Click **Restart Now** when prompted

> Note: this p2f file cannot be used to update plugins to newer versions — only for fresh installations.

> **Apple Silicon:** The SAP JVM Profiler plugin may block this installation. If it does, use the Eclipse x86_64 installer — see [Java on ARM based Mac troubleshooting](#java-on-arm-based-mac-troubleshooting).

The p2f file installs:
- GWT Plugin ([github.com/gwt-plugins/gwt-eclipse-plugin](https://github.com/gwt-plugins/gwt-eclipse-plugin))
- GWT SDM Debug Bridge / SDBG ([sdbg.github.io](http://sdbg.github.io/))
- Easy Shell ([anb0s.github.io/EasyShell](https://anb0s.github.io/EasyShell/))
- Memory Analyzer ([eclipse.org/mat](https://www.eclipse.org/mat/))
- SAP JVM Profiler ([tools.hana.ondemand.com](https://tools.hana.ondemand.com))
- UMLet ([umlet.com](https://www.umlet.com/))
- AssistAI ([marketplace.eclipse.org](https://marketplace.eclipse.org/content/assistai-eclipse-ide-mcp-server-ai-agents))
- Various updates to pre-installed plugins

To use the AssistAI plugin with an AI coding assistant (e.g. Claude Code), add its MCP server configuration to `~/.claude.json`. See [eclipse-chatgpt-plugin](https://github.com/gradusnikov/eclipse-chatgpt-plugin) for setup instructions.

### Import Preferences

1. **File ⇒ Import ⇒ General ⇒ Preferences**
2. Click **Browse...** and select `configuration/eclipse-preferences.epf` from the repository
3. Click **Finish**, then **Restart**

### Required Settings

After restarting, open Preferences:
- **Mac:** **Eclipse ⇒ Settings**
- **Windows:** **Window ⇒ Preferences**

Apply the following:

- **GWT ⇒ GWT Settings ⇒ Add...** — select the GWT SDK folder you unpacked in step 6, give it a name, click **OK**, select it, **Apply and Close**
- **GWT ⇒ Errors/Warnings** — set **"Missing SDK"** to **Ignore**
- **Java ⇒ Installed JREs ⇒ Add... ⇒ Standard VM ⇒ Next** — click **Directory...**, select your Java 8 folder, **Finish**, select it, **Apply**
- **Java ⇒ Installed JREs ⇒ Execution Environments** — select **JavaSE-1.8**, tick your Java 8 JRE, **Apply** (if not listed, open and close the preferences window once)
- **Java ⇒ Code Style ⇒ Formatter ⇒ Import...** — select `java/CodeFormatter.xml` from the repository
- **Web ⇒ Client-side JavaScript ⇒ Code Style ⇒ Formatter ⇒ Import...** — select `java/CodeFormatter_JavaScript.xml` from the repository (ensures correct formatting of JavaScript Native Interface (JSNI) implementations)
- **Java ⇒ Compiler** — set Compiler compliance level to **1.8**
- **General ⇒ Web Browser** — add Chrome: click **New...**, browse to your Chrome installation, set `%URL%` as the parameter, select it as the current browser

### Launch Configuration Variables

The preferences import already creates all the variables listed below with empty values. You just need to fill in the values for the ones you need. Open them via:

> **Note:** All these variables are optional for basic local development — the app runs fine without any of them. Only fill in the ones you actually need for a specific feature.
- **Mac:** **Eclipse ⇒ Settings ⇒ Run/Debug ⇒ String Substitution**
- **Windows:** **Window ⇒ Preferences ⇒ Run/Debug ⇒ String Substitution**

`CHARGEBEE_SITE_LIVE`, `CHARGEBEE_API_KEY_LIVE`, and `ORC_API_KEY` are not created by the preferences import — add them manually if needed.

| Variable | Purpose | Value |
|---|---|---|
| `GOOGLE_MAPS_AUTHENTICATION_PARAMS` | Google Maps API access | Use `key=AIzaSyD1Se4tIkt-wglccbco3S7twaHiG20hR9E` for local testing, or ask your team lead for the SAP key |
| `GITHUB_TOKEN` | GitHub API access | Can be empty, or set to a personal access token (PAT) for GitHub API requests |
| `YOUTUBE_API_KEY` | YouTube API access | Create your own at [console.cloud.google.com](https://console.cloud.google.com) |
| `MANAGE2SAIL_ACCESS_TOKEN` | Manage2Sail results import | Ask your team lead |
| `CHARGEBEE_SITE` + `CHARGEBEE_API_KEY` | ChargeBee payment testing | Use `sailytics-test` for site + test API key. Ask your team lead |
| `CHARGEBEE_SITE_LIVE` + `CHARGEBEE_API_KEY_LIVE` | ChargeBee live — use with caution | Ask your team lead |
| `POLAR_DATA_BEARER_TOKEN` | Polar data from sapsailing.com | Ask your team lead |
| `WIND_ESTIMATION_MODEL_BEARER_TOKEN` | Wind estimation data | Ask your team lead |
| `SAPSAILING_BEARER_TOKEN` | Wind estimation model training | Ask your team lead |
| `ORC_API_KEY` | ORC public certificate tests | See [ORC API key setup](#tests-requiring-api-secrets) below |

**Android SDK variable** (only if working on mobile apps):
- **Java ⇒ Build Path ⇒ Classpath Variables** — create `ANDROID_HOME` pointing to your Android SDK location (e.g. `C:\Users\<user>\AppData\Local\Android\Sdk` or `/usr/local/android-sdk-linux`)

---

## Build and Run

### 1. Import Projects

1. **File ⇒ Import ⇒ General ⇒ Projects from Folder or Archive**
2. Set the source to the `java/` subdirectory of the repository
3. Enable **"Search for nested projects"**
4. Make sure **"Smart Import"** is **not** selected
5. Click **Finish**

### 2. Set the Target Platform

1. Open Preferences (**Mac:** **Eclipse ⇒ Settings** / **Windows:** **Window ⇒ Preferences**) ⇒ **Plug-in Development ⇒ Target Platform**
2. Select **Race Analysis Target** — located at `com.sap.sailing.targetplatform/definitions/race-analysis-p2-remote.target`
3. Wait until the target platform resolves completely

If the target platform fails to resolve, see [Target Platform Reload Issues](#target-platform-reload-issues).

### 3. Clean Build

**Project ⇒ Clean... ⇒ Clean all projects ⇒ OK**

### 4. One-Time SDM Warm-Up

Before running the main app for the first time, three auxiliary GWT modules need to be warmed up once. Run each launch config, wait for a successful start, then stop it:

1. Run **GWT Dashboards SDM** → wait for `Code server started` in the Console → stop it
2. Run **GWT Security SDM** → wait for `Code server started` → stop it
3. Run **GWT xdStorage Sample SDM** → wait for `Code server started` → stop it

Find these in the **debug dropdown** (the arrow next to the bug icon 🐛 in the toolbar), or via **Run ⇒ Debug Configurations... ⇒ GWT Development Mode with SDM**.

> You only need to do this once per fresh workspace. Skipping this step will cause a blank white page in the AdminConsole.

### 5. Run the Application

Make sure MongoDB and RabbitMQ are running, then:

1. Run **GWT Sailing SDM** from the debug dropdown — leave it running
   - Wait for `Code server started in X s` in the Console
2. Run **Sailing Server (No Proxy)** from the debug dropdown — leave it running
   - Wait until the Console shows activity (e.g. tracking events, SecurityService started)

### 6. Open the AdminConsole

1. Click the **Development Mode** tab at the bottom of Eclipse
2. Double-click **`AdminConsole.html`** in the list to open it in your browser
3. The first load triggers GWT compilation — this takes 1–3 minutes. Watch the GWT Sailing SDM Console for `Compile completed`
4. After compilation the page may need one reload to render
5. Log in with: **admin** / **admin**

### 7. Load a Test Event

1. In the AdminConsole, click **Connectors** in the left panel
2. Click **Add TracTrac Connection** and fill in:
   - **JSON URL:** `http://event.tractrac.com/events/event_20170922_DeutscheJu/jsonservice.php`
   - **TracTrac API token:** `e1c8618d5da19eb97a08aafe93ccf11374d83c92`
3. Click **List Races**

For more test events see [bug#6170](https://github.com/eclipse-sailing-analytics/sailing-analytics/issues/6170).

### 8. SAP JVM Profiler

If you installed SAPJVM and the SAP JVM Profiler plugin (included via the p2f file), you can open the profiling perspective: **Window ⇒ Perspective ⇒ Open Perspective ⇒ Profiling**.

### 9. Debugging with Breakpoints

To use breakpoints, do **not** click the URLs in the Development Mode tab directly. Instead:
- Open **Run ⇒ Debug Configurations...**
- Find **Debug AdminConsole** under **Launch Browser**
- Change the browser search order so Chrome is leftmost
- Launch from there

This is necessary because SDBG (the GWT debugger) only works with Chrome. See [GWT Super Dev Mode](wiki/howto/development/super-dev-mode) for more details.

---

## Optional

### Other Useful Tools

- **Merge Conflict Tools**

  kdiff3 or p4merge are useful for resolving Git merge conflicts graphically, if you prefer not to use Eclipse/eGit.

- **Cygwin / Git Bash (Windows only)**

  [Cygwin](http://www.cygwin.com/) or [Git Bash](https://git-scm.com/downloads) are useful on Windows for running Bash scripts. Note that newer versions of Cygwin may have a different home folder than your Windows home folder — see [this thread](https://stackoverflow.com/questions/1494658/how-can-i-change-my-cygwin-home-folder-after-installation) if you run into issues.

  Mac has a built-in terminal that handles all Bash scripts — no extra tool needed.

### Full Maven Build

Only needed if you want to build a full release or work with the Maven build system.

- **Maven**

  Maven is a build tool used to compile all Java code, run tests, and package everything into a deployable product. For daily development in Eclipse you don't need it, but you do need it to build a full release or run certain build scripts.

  - **Mac:** `brew install maven`
  - **Windows:** download from [maven.apache.org](http://maven.apache.org) — setup guide at [maven.apache.org/guides/getting-started/windows-prerequisites.html](https://maven.apache.org/guides/getting-started/windows-prerequisites.html)
  - Make sure `mvn` is in your PATH

  **Configure Maven to use the correct JRE:**
  1. Copy `configuration/maven-settings.xml` (or `configuration/maven-settings-proxy.xml` inside the SAP VPN) **and** `toolchains.xml` from the repository root into:
     - **Mac:** `~/.m2`
     - **Windows:** `%USERPROFILE%\.m2`
  2. Rename `maven-settings.xml` to `settings.xml`
  3. Edit `toolchains.xml` in that folder and set the paths to your JDKs — this tells Maven where your Java 8 and Java 17 installations are

- **Ant**

  Ant is a build tool used to compile and package Java projects. In this project it is only needed if you want to modify and rebuild the custom GWT fork from source — something most developers never need to do since the pre-built release is already available on GitHub (see step 6 in Installations).

  - **Mac:** `brew install ant`
  - **Windows:** see [ant.apache.org/manual/install.html](https://ant.apache.org/manual/install.html) and add to PATH

- **Build for Deployment**

  This is not part of the daily development workflow — only run this when building a full release for deployment. It uses Maven internally to compile everything, run tests, and package the product.

  **Mac:** open a terminal in the repository root and run:

  ```bash
  ./configuration/buildAndUpdateProduct.sh build [-t] [-b] [-p]
  ```

  **Windows:** open Git Bash or Cygwin in the repository root and run the same command.

  Options:
  - `-t` — skip tests
  - `-b` — build one GWT permutation only (Chrome/English) — faster
  - `-p` — use proxy (required inside the SAP VPN)

  Options can be combined, e.g. `build -t -b` to skip tests and build faster. Run without arguments for usage help.

- **Using Other GWT Modules**

  If you need to use a GWT module from another bundle in your code, you need to wire it up in a few places depending on whether you are working in Eclipse or building with Maven.

  **For Eclipse build:**
  - In `MANIFEST.MF` — add the module name under dependencies
  - In `*.gwt.xml` — add `<inherits name="-modulename-.-gwt.xml file name-" />`
  - In **Debug Configurations ⇒ Classpaths** — add the source folder for the module

  **For Maven build**, add a dependency in `pom.xml`:

  ```xml
  <dependency>
    <groupId>com.sap.sailing</groupId>
    <artifactId>com.sap.sailing.domain.common</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <classifier>sources</classifier>
  </dependency>
  ```

### Android App Development

Only needed if you are working on the mobile companion apps in `mobile/`.

The Android apps can be built with Android Studio, IntelliJ IDEA, or the Gradle command line. Android Studio is built on top of IntelliJ IDEA so either works.

1. On the Welcome Screen choose **Import Project (Eclipse, ADT, Gradle, etc.)**
2. Navigate to the project root and select `build.gradle` (all modules are defined in `settings.gradle`)
   - It will download all necessary Gradle runtime files
   - You will see floating messages at the top right:
     - Ignore "non-managed pom.xml file..." messages
     - Choose **"add root"** from the "Unregistered VCS root detected" message (you can do this later if you missed it)
3. Set up the Android SDK: **Tools ⇒ Android ⇒ SDK Manager** and install:
   - From **Tools** (be careful not to update existing tools unintentionally):
     - Android SDK Tools
     - Android SDK Platform-tools
     - Android SDK Build-tools 22.0.1
   - Everything under **Android 5.1.1 (API 22)**
     - System Images are optional — only needed for emulators, which can't be fully used anyway due to missing Google Play Services
   - From **Extras:**
     - Android Support Repository
     - Google Repository
     - Google USB Driver (Windows only)
4. To view all modules: in the **Project** panel on the left (labelled **"1: Project"**) switch the view from **Android** to **Project**
5. Use the dropdown at the top to switch between mobile projects and launch using the buttons next to it:
   - **Run** — starts the app on a real device or emulator
   - **Debug** — starts the app with an attached debugger
   - **Attach Debugger** — useful if the app is already running and you want to start debugging against the sources

> Make sure `git` is in your system PATH — otherwise the Gradle build will fail.

### Tests Requiring API Secrets

Only needed if you want to run tests that require external API keys.

- **ORC API Key**

  ORC (Offshore Racing Congress) is the international authority that publishes performance certificates for sailing boats. Each certificate contains detailed data about how fast a boat can sail at different wind angles and speeds. This project uses the ORC API to fetch these certificates and compare a boat's actual race performance against its theoretical performance.

  Required only if you want to run ORC public certificate tests locally (e.g. `TestORCPublicCertificateDatabase`, `TestORCPerformanceCurve`).

  Without the key these tests **fail** (not skip) intentionally, so misconfiguration is noticed. Offline tests in the same classes still run.

  To get a key:
  1. Sign in at [sas.orc.org](https://sas.orc.org/)
  2. Open the [Developers page](https://sas.orc.org/developers.html) and request API access — describe your project and how you will use the API
  3. Once ORC grants access (confirmed by email), create your key on that same Developers page
  4. The key is shown **only once** — store it safely. If lost, revoke and create a new one.

  Alternatively, ask your team lead for a shared key.

  Add `ORC_API_KEY` as an Eclipse variable (Run/Debug ⇒ String Substitution) and reference it as an environment variable in the test launch configuration. The adapter reads from the `ORC_API_KEY` environment variable and calls `https://sas.orc.org/api/{key}/`. See the [API documentation](https://sas.orc.org/api-docs.php) for details.

---

## Troubleshooting

### App Does Not Load After Starting

If the app starts but does not load in the browser, try the following steps:

1. Stop all running launch configurations in Eclipse (GWT Sailing SDM and Sailing Server)
2. Kill any remaining Java processes to make sure ports are fully released (see [Port Already in Use](#port-already-in-use) below)
3. In the **Package Explorer**, expand `com.sap.sailing.gwt.ui` and delete all folders starting with `com.sap.sailing.gwt.*` inside it
4. Select all `com.sap.*` folders in the `java/` folder, right-click and **Refresh** (or press **F5**) — wait for the loading bar in the bottom right to finish
5. Run **Project ⇒ Clean** and wait for it to complete
6. Re-run the three warm-up SDMs first — run each, wait for `Code server started`, then stop it:
   - **GWT Dashboards SDM**
   - **GWT Security SDM**
   - **GWT xdStorage Sample SDM**
7. Then restart **GWT Sailing SDM** and **Sailing Server** as usual

### Port Already in Use

If you see errors like `Port 12001 already in use` or `Port 8888 already in use`:

**Mac:**
```bash
lsof -i :12001       # find the PID holding the port
kill <PID>
```

**Windows:** open Task Manager → **Details** tab → find the `java.exe` process → right-click → **End Task**. Or use PowerShell:
```powershell
netstat -ano | findstr :12001    # find the PID
taskkill /PID <PID> /F
```

Then restart the affected launch config in Eclipse.

### Target Platform Reload Issues

If the target platform fails to resolve via **Preferences ⇒ Plug-in Development ⇒ Target Platform** (Mac: **Eclipse ⇒ Settings ⇒ Plug-in Development ⇒ Target Platform** / Windows: **Window ⇒ Plug-in Development ⇒ Target Platform**):

1. Open the target file directly (`com.sap.sailing.targetplatform/definitions/race-analysis-p2-remote.target`) and try reloading from there
2. Restart Eclipse after the reload
3. Run **Project ⇒ Clean** and rebuild
4. If errors persist, clear the plugin bundle cache at `WORKSPACE_HOME/.metadata/.plugins/org.eclipse.pde.core/.bundle_pool/plugins`

### Java on ARM Based Mac Troubleshooting

On Apple Silicon Macs some graphical Java functions (`javax.imageio.ImageIO`, `java.awt.Graphics2D`) may hang silently without an error message.

Fix: add `-Djava.awt.headless=true` to the JVM arguments of the affected launch configuration. See [this StackOverflow thread](https://stackoverflow.com/questions/13796611/imageio-read-with-mac) for more details.

For issues installing the SAP JVM Profiler plugin on Apple Silicon:
- Use the Eclipse **x86_64** installer instead of aarch64 — it runs under Rosetta 2 and allows the profiler to install, though it takes longer due to the translation layer

### Git Line Ending Issues

The project uses `.gitattributes` to enforce Unix line endings for `.java` files. This can produce large diffs when merging branches with mixed line endings.

To reduce line-ending conflicts during a merge:
```bash
git merge -Xignore-space-at-eol eclipse/main
# or, to ignore all whitespace changes:
git merge -Xignore-space-change eclipse/main
```

For diffs:
```bash
git diff --ignore-space-at-eol
git diff --ignore-space-change
```

In the Eclipse merge editor: right-click and select **Ignore White Space**.

**Phantom changes** (files showing as modified without real content changes):
```bash
git checkout HEAD path/to/file
```

### Enable Missing Git Integration (IntelliJ / Android Studio)

1. Navigate to **VCS ⇒ Enable Version Control Integration**
2. Choose **git** in the dropdown
3. The current branch should appear in the bottom status bar

---

## Committer Workflows

> **This section is only relevant for committers** — developers who have write access to both the upstream (eclipse-sailing-analytics) and downstream (SAP) repositories. If you are a new developer just getting started, skip this entire section.

### Create a Jenkins Job

If you want Jenkins to run a build when you push your branch:

```bash
cd configuration
./createJenkinsJobForIssue.sh <issue-number>
```

This creates a build job for a branch named `bug<issue-number>` and includes the issue summary in the job description.

- **Windows:** disable web shields in antivirus software to allow `curl` to work
- **Mac:** if the script fails, install gnu-sed via Homebrew: `brew install gnu-sed`

### Development Environment

Read the [development environment](https://wiki.sapsailing.com/wiki/info/landscape/development-environment) page and in particular the section on pushing to main.

### Hints for Eclipse Azimuth Sailing Analytics Committers

1. **Synchronizing Eclipse Upstream into SAP Downstream**

   The upstream (Eclipse) and downstream (SAP) repositories need to be kept in sync. Whenever new changes land in the upstream, a committer needs to merge them into the downstream.

   This is done using the script `configuration/merge-upstream-to-downstream.sh`. Instead of pushing directly, the script creates a **pull request** so the changes can be reviewed first. The PR is authored from a bot account (`eclipse-sailing-analytics-bot`), which leaves your own committer account free to review and approve it — the downstream branch-protection rules require this.

   **What the script does:**
   - Fetches the latest from upstream and downstream
   - Aborts early if upstream has nothing new (so it never opens an empty PR)
   - Merges downstream then upstream into the bot's fork branch
   - Pushes and opens (or updates) the PR — with the incoming commit subjects listed in the PR body

   **Before you can run it, you need:**
   - A secondary GitHub account (the bot account) with a fork of the downstream repository, set up as a remote with its PAT embedded in the URL. This one-time browser setup is described in [Setting up a fork account for the merge script](https://wiki.sapsailing.com/wiki/howto/development/fork-account-setup).
   - The [`gh` CLI](https://cli.github.com/) installed and on your `PATH`.

   **Running the script:**

   The script has options like which remote to use. Instead of typing them every time, you can set them once as environment variables in `~/.bashrc`. For example, `MERGE_U2D_FORK_REMOTE` tells the script which fork remote to use — set it once and you can run the script with no extra arguments:
   ```bash
   export MERGE_U2D_FORK_REMOTE=myfork  # replace myfork with your fork remote name, e.g. eclipse-sailing-analytics-bot
   configuration/merge-upstream-to-downstream.sh
   ```
   Run `configuration/merge-upstream-to-downstream.sh -h` for the full list of options and their current defaults.

   **Tab completion (optional):** If you source `configuration/merge-upstream-to-downstream.bash-completion` from your `~/.bashrc`, pressing `Tab` while typing the script command will auto-complete option names and remote/branch names — a small convenience:
   ```bash
   source /path/to/configuration/merge-upstream-to-downstream.bash-completion
   ```
   Or create a symlink (a shortcut that points to the file) in your Bash-completion directory so it is picked up automatically without needing to source it manually:
   ```bash
   ln -s "$PWD/configuration/merge-upstream-to-downstream.bash-completion" ~/.local/share/bash-completion/completions/merge-upstream-to-downstream.sh
   ```

2. **Set Up the Fork Remote and Its PAT**

   A **PAT (Personal Access Token)** is a GitHub password substitute — instead of using your actual GitHub password, you generate a token with specific permissions (e.g. "can push to this repo"). It is more secure because you can revoke it at any time without changing your password. In this workflow the PAT is embedded directly in the remote URL (`https://<PAT>@github.com/...`) so the sync script can authenticate automatically without prompting for credentials.

   Install the [GitHub CLI (`gh`)](https://cli.github.com/) and have a personal access token (PAT) for `eclipse-sailing-analytics-bot` available. The token must allow pushing to the bot's fork and opening pull requests against `SAP/sailing-analytics`. Run the following from the repository root in Bash (or Git Bash on Windows).

   Remotes used:

   | Role | Remote | Local branch |
   |---|---|---|
   | Eclipse upstream | `eclipse` | `eclipse-main` |
   | SAP downstream | `sap` | `sap-main` |
   | Bot fork | `eclipse-sailing-analytics-bot` | `eclipse-sailing-analytics-bot-sap-main` |

   Add upstream and downstream remotes if not already configured:
   ```bash
   git remote add eclipse git@github.com:eclipse-sailing-analytics/sailing-analytics.git
   git remote add sap git@github.com:SAP/sailing-analytics.git
   ```

   The fork remote must contain the bot PAT in the form `https://<PAT>@github.com/owner/repository`. To add or update it:
   ```bash
   read -r -s -p 'PAT for eclipse-sailing-analytics-bot: ' fork_pat
   printf '\n'
   if git remote get-url eclipse-sailing-analytics-bot >/dev/null 2>&1; then
     git remote set-url eclipse-sailing-analytics-bot \
       "https://${fork_pat}@github.com/eclipse-sailing-analytics-bot/sailing-analytics"
   else
     git remote add eclipse-sailing-analytics-bot \
       "https://${fork_pat}@github.com/eclipse-sailing-analytics-bot/sailing-analytics"
   fi
   unset fork_pat
   ```

3. **Register a Credential Helper for the Fork**

   Some Git versions have a bug where they accidentally strip the embedded PAT from the remote URL during certain HTTPS operations — causing the push to fail and ask for credentials even though the token is already in the URL. The credential helper below is a workaround: it tells Git to always read the PAT directly from the fork remote URL instead of asking the user.

   Run this once per clone:

   ```bash
   credential='credential.https://github.com/eclipse-sailing-analytics-bot/sailing-analytics'
   git config --local "$credential.useHttpPath" true
   git config --local --replace-all "$credential.helper" ''
   git config --local --add "$credential.helper" '!f() {
     if test "$1" = get; then
       url=$(git remote get-url eclipse-sailing-analytics-bot) &&
       pat=$(printf "%s" "$url" | sed -nE "s#^https://([^@/:]+)@.*#\1#p") &&
       test -n "$pat" &&
       printf "username=x-access-token\npassword=%s\n\n" "$pat"
     fi
   }; f'
   ```

   These settings live in `.git/config` and are not distributed by commits. Each committer using this workflow configures them in each clone.

   To manually push the fork branch without running the full merge script:
   ```bash
   git push eclipse-sailing-analytics-bot eclipse-sailing-analytics-bot-sap-main:main
   ```

4. **Initialize Local Branches and Run the Merge**

   Fetch the three remotes:
   ```bash
   git fetch eclipse
   git fetch sap
   git fetch eclipse-sailing-analytics-bot
   ```

   Create local branches if they don't exist:
   ```bash
   git branch --track eclipse-main eclipse/main
   git branch --track sap-main sap/main
   git branch --track eclipse-sailing-analytics-bot-sap-main eclipse-sailing-analytics-bot/main
   ```

   Run the merge script:
   ```bash
   ./configuration/merge-upstream-to-downstream.sh \
     --fork-remote eclipse-sailing-analytics-bot \
     --upstream-remote eclipse \
     --downstream-remote sap
   ```

   Use `./configuration/merge-upstream-to-downstream.sh --help` for different remote or branch names. After a successful run, review the resulting pull request using your own committer account.

---

## Further Reading

- [Refactoring Patterns](https://refactoring.guru/) — useful cheatsheet for design patterns
- [The Pragmatic Programmer](https://en.wikipedia.org/wiki/The_Pragmatic_Programmer)
- [Gang of Four Design Patterns](http://www.amazon.de/Patterns-Elements-Reusable-Object-Oriented-Software/dp/0201633612) — knowing at least some of it will help you find your way around the codebase
- [Onboarding Glossary](https://wiki.sapsailing.com/wiki/howto/glossary)
- [RaceCommittee App](wiki/info/mobile/racecommittee-app)
- [GWT Super Dev Mode](wiki/howto/development/super-dev-mode) — debugging GWT with breakpoints

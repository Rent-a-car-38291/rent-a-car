# Deploying to Azure

Every merge into `main` builds the API and the web portal, pushes them as one Docker image to GitHub Container Registry and deploys it to an Azure Web App. The API serves the portal at its own address, https://rentacar.azurewebsites.net/. That address must still be in `CORS_ORIGINS` (step 5): browsers send an `Origin` header when they load the portal's JavaScript modules, and the API refuses any origin it does not list. Pull requests only build and test. A newer push to the same branch cancels the run that is still going (see `concurrency` in [.github/workflows/build.yml](../.github/workflows/build.yml)).

```
merge into main ─► GitHub Actions: test, build, package jar and web portal (release)
                     └─► docker push ghcr.io/rent-a-car-38291/rent-a-car-api:<commit>
                           └─► Azure Web App (Linux, container) ─► Azure Database for PostgreSQL
```

Local development does not change: `docker compose up -d` and `./kotlin run -m api` in `api/`. The app picks its API by itself (`defaultServerUrl()` in [frontend/shared/src/Platform.kt](../frontend/shared/src/Platform.kt) and its platform versions). The Android emulator and the iOS simulator use your local API. A real phone uses Azure. The web portal on https uses the address it was loaded from (the API on Azure), and on plain http the API on port 8080 of the machine that serves it.

## What runs where now

| Resource | Name | Region |
|---|---|---|
| Resource group | `rent-a-car` | (Belgium Central, only its metadata) |
| PostgreSQL Flexible Server, B1ms | `rentacar-db-denmarkeast`, database `rentacar` | Denmark East |
| App Service plan, F1 | `rentacar-plan` | Denmark East |
| Web App | `rentacar`, https://rentacar.azurewebsites.net | Denmark East |

The admin user is `rentacarADMINdb`. The password is only in Azure and in your password manager.

## What it costs (Azure for Students)

Azure for Students gives $100 credit for 12 months, with no credit card. It renews each year while you are a student. When the credit runs out, Azure **disables** the subscription instead of charging you.

| Resource | Tier | Price |
|---|---|---|
| Web App | Free F1 (Linux, containers allowed) | Free. Limits: 60 CPU minutes a day, 1 GB RAM, 1 GB storage, no Always On. |
| PostgreSQL Flexible Server | Burstable B1ms, 32 GB | 750 hours a month free for 12 months, on the free-services list. Otherwise about $13 a month from the credit. |
| Container registry | GitHub Container Registry | Free for public images. Azure Container Registry would cost about $5 a month. |

With 4 users, F1 should be enough. The catch is the cold start: after about 20 idle minutes the app sleeps, and the first request then takes 20 to 60 seconds while the JVM starts. If the app shows **"QuotaExceeded"**, it used up its daily CPU minutes. In that case go to **App Service plan > Scale up** and pick **B1** (about $13 a month from the credit, Always On, no daily limit).

## One-time setup

All steps are in the Azure portal, https://portal.azure.com.

### 1. Find the regions you may use

Student subscriptions only allow some regions. In the portal search bar, open **Policy**, then **Assignments**, then the assignment **Allowed resource deployment regions**, then **View assignment** and **Parameters**. Pick one region from that list (the closest to the Netherlands that is allowed) and use it for every step below. If you pick another region, creation fails with `RequestDisallowedByAzure`.

For this subscription the list was Belgium Central, Norway East, Sweden Central, Denmark East and Austria East. B1ms had no free capacity in Belgium Central and Sweden Central (`RegionalAllocationFailed`), Norway East blocks new databases and Austria East does not offer B1ms (`SkuNotAvailable`). Denmark East worked. A failed create keeps its server name reserved in the resource group, so a retry in another region needs a new name.

### 2. Create a resource group

A resource group is a folder for everything this project uses. Deleting it deletes everything in it.

**Resource groups > Create**. Name it `rent-a-car`, choose your region, then **Review + create**.

### 3. Create the database

Search for **Azure Database for PostgreSQL flexible servers**, then **Create**.

- **Basics**
  - Resource group: `rent-a-car`. Server name: for example `rentacar-db` (this becomes `rentacar-db.postgres.database.azure.com`). Region: yours. PostgreSQL version: **17** (the same version as `docker-compose.yml`).
  - Workload type: **Development**. Then **Configure server**: **Burstable, Standard_B1ms**, storage **32 GiB**, storage autogrow **off**. Storage above 32 GB is not free.
  - High availability: **off**.
  - Authentication: **PostgreSQL authentication only**. Admin username `rentacar`, plus a strong password. Save the password in your password manager.
- **Networking**
  - Connectivity: **Public access**.
  - Tick **Allow public access from any Azure service within Azure to this server**. This lets the Web App connect. The password and TLS still protect the database.
  - Optional: **Add current client IP address**, if you want to connect from your laptop with IntelliJ's database tool.
- **Review + create**. Creation takes about 5 to 10 minutes.

When it is ready, open the server, go to **Databases**, click **+ Add**, and name the database `rentacar`. The API creates the tables itself on its first start.

### 4. Create the Web App

Search for **App Services**, then **Create > Web App**.

- **Basics**
  - Resource group: `rent-a-car`. Name: for example `rentacar-api` (it must be unique across Azure).
  - Publish: **Container**. Operating system: **Linux**. Region: yours.
  - Pricing plan: create a new one and choose **Free F1**.
- **Container**: leave the quickstart sample image. The first deploy from GitHub replaces it.
- **Review + create**.

Open the Web App. The **Default domain** on its **Overview** page is your API's address, for example `rentacar-api-abc123.westeurope-01.azurewebsites.net`.

### 5. Give the Web App its settings

Go to Web App > **Settings > Environment variables > App settings** and add each row below with **+ Add**. Then click **Apply** at the bottom. These values replace the local defaults in `api/resources/application.yaml`.

| Name | Value |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://rentacar-db.postgres.database.azure.com:5432/rentacar?sslmode=require` |
| `DATABASE_USER` | `rentacar` |
| `DATABASE_PASSWORD` | the password from step 3 |
| `KTOR_DEVELOPMENT` | `false` (this hides Swagger UI in production) |
| `IMAGES_DIRECTORY` | `/home/uploads` |
| `WEBSITES_ENABLE_APP_SERVICE_STORAGE` | `true` (keeps `/home` across restarts, so car photos survive a deploy) |
| `WEBSITES_PORT` | `8080` |
| `CORS_ORIGINS` | `https://<default domain>`, the Web App's own address (without it the web portal stays on its loader) |

### 6. Let GitHub deploy

1. Go to Web App > **Settings > Configuration > General settings**. Turn **SCM Basic Auth Publishing Credentials** **On**, then **Save**. New apps have this off, and without it you cannot download the publish profile.
2. Go to Web App > **Overview** and click **Download publish profile**. This downloads a file that contains a password, so do not commit it.
3. On GitHub, open the repository, then **Settings > Secrets and variables > Actions**:
   - On the **Secrets** tab, click **New repository secret**. Name: `AZURE_WEBAPP_PUBLISH_PROFILE`. Value: the full contents of the downloaded file.
   - On the **Variables** tab, click **New repository variable**. Name: `AZURE_WEBAPP_NAME`. Value: the name from step 4 (`rentacar-api`).
4. Delete the downloaded file.

### 7. First deploy

1. Merge a pull request into `main`, or re-run the latest `main` run under **Actions**. The run shows the steps Package, Build and push image, and Deploy to Azure.
2. The first push creates the package `rent-a-car-api` on GitHub. Open the organisation's **Packages** tab and check that the package is **Public**. If it is not, go to **Package settings > Change visibility > Public**. Azure can only pull a public image without credentials.
3. Open `https://<default domain>/cars`. The first request after a deploy or an idle period can take up to a minute.
4. Paste the address into `AZURE_API_URL` in [frontend/shared/src/Platform.kt](../frontend/shared/src/Platform.kt).

### 8. Set a budget alert (recommended)

Go to **Cost Management > Budgets > Add**. Set the scope to your subscription and the amount to €10 a month, with an e-mail alert at 50%. You will then hear about it well before the credit runs out.

## When something goes wrong

- **The app does not start.** Check Web App > **Monitoring > Log stream** for the Ktor log. Most causes are a typo in `DATABASE_URL` or a database named something other than `rentacar`.
- **"Image pull failed".** The GitHub package is still private (step 7.2).
- **The deploy step fails with 401.** SCM Basic Auth is off, or the publish profile is out of date. Download it again and update the secret.
- **"QuotaExceeded".** F1 ran out of CPU minutes for today. Wait until tomorrow, or scale up to B1.

# 🚀 How to Start the Backend (Nexus OBE)

> **Important Note:**  
> The backend `nexusobe` is a **Java Spring Boot (Gradle)** application, **not a Node.js project**. Running `node server.js` will not work because the backend is powered by Spring Boot and Gradle.

---

## 📋 Prerequisites

1. **Java Development Kit (JDK 17 or higher)**
   - Check if installed:
     ```powershell
     java -version
     ```
   - If not installed, install JDK 17 or 21 (e.g. from [Adoptium Eclipse Temurin](https://adoptium.net/) or Oracle).

2. **PostgreSQL Database**
   - Ensure PostgreSQL server is running locally on port `5432`.
   - Make sure database `nexusobe_db` exists:
     ```sql
     CREATE DATABASE nexusobe_db;
     ```
   - Verify or edit database credentials in [`nexusobe/src/main/resources/application.properties`](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/resources/application.properties):
     ```properties
     spring.datasource.url=jdbc:postgresql://localhost:5432/nexusobe_db
     spring.datasource.username=postgres
     spring.datasource.password=tiger
     ```

---

## ⚡ Quick Start

### Option 1: Using Gradle Wrapper (Recommended)

1. Open PowerShell or Command Prompt.
2. Navigate to the `nexusobe` directory:
   ```powershell
   cd c:\Users\hsri5\OneDrive\Desktop\Nexus\nexusobe
   ```
3. Run the Spring Boot application using the Gradle wrapper:
   - **On Windows (PowerShell / CMD):**
     ```powershell
     .\gradlew.bat bootRun
     ```
   - **On Git Bash / Linux / macOS:**
     ```bash
     ./gradlew bootRun
     ```

4. Once started, the backend server will run on:
   ```
   http://localhost:8080
   ```

---

### Option 2: Running from IntelliJ IDEA or Eclipse / VS Code

1. Open the [`nexusobe`](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe) folder in your IDE as a **Gradle Project**.
2. Locate the main application file:
   - [`nexusobe/src/main/java/com/nandhatech/nexusobe/NexusobeApplication.java`](file:///c:/Users/hsri5/OneDrive/Desktop/Nexus/nexusobe/src/main/java/com/nandhatech/nexusobe/NexusobeApplication.java)
3. Click **Run** or **Debug**.

---

### Option 3: Build & Run Executable JAR

If you want to package the backend into a standalone jar:
```powershell
cd c:\Users\hsri5\OneDrive\Desktop\Nexus\nexusobe
.\gradlew.bat build -x test
java -jar build/libs/nexusobe-0.0.1-SNAPSHOT.jar
```

---

## 🛠️ Common Troubleshooting

| Issue | Solution |
| :--- | :--- |
| `Cannot find module '.../server.js'` | Backend is Java/Spring Boot. Use `.\gradlew.bat bootRun`, not `node server.js`. |
| `Connection to localhost:5432 refused` | Ensure PostgreSQL service is started in Windows Services (`services.msc`). |
| `password authentication failed for user "postgres"` | Update `spring.datasource.password` in `application.properties` to match your Postgres password. |
| `database "nexusobe_db" does not exist` | Open `psql` or pgAdmin and run `CREATE DATABASE nexusobe_db;`. |
| `Port 8080 was already in use` | Another process is using port 8080. Kill the process or configure `server.port=8081` in `application.properties`. |
| PowerShell Execution Policy error | Run `Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass` and retry. |

# StudyCircle with Spring Boot

StudyCircle helps students find classmates working on related doubts or volunteers who can explain a topic. This version is a standalone Spring Boot project with its own MySQL database.

## Run on Windows

Install **JDK 17 or newer** and **MySQL Server 8.0**. Open PowerShell in this folder and run:

```powershell
.\run-local.ps1
```

Open [http://127.0.0.1:8081](http://127.0.0.1:8081) after Tomcat starts. The launcher uses Maven on your PATH or downloads a verified Maven binary into `.tools`. The first build needs internet access for dependencies. The launcher starts an isolated MySQL instance on port `33317` from the installed binaries. Its records and Windows user-encrypted credentials live under `.local`. Press Ctrl+C to stop the website. The local MySQL instance can be reused on the next launch.

If MySQL is installed elsewhere, set `STUDYCIRCLE_SPRING_MYSQL_BIN` to its `bin` directory. Use `.\run-local.ps1 -Port 8082` if the default web port is busy. Use `.\run-local.ps1 -BuildOnly` to build the runnable JAR without starting either server.

### Use an existing MySQL server

Create an empty database named `studycircle_spring`. Create a dedicated app user and grant it `SELECT, INSERT, UPDATE, DELETE, CREATE, REFERENCES` on that database. Spring runs `src/main/resources/schema.sql` on startup. If you apply the schema as an administrator first, set `STUDYCIRCLE_SPRING_SQL_INIT=never` and grant the app user only the first four permissions.

Set `STUDYCIRCLE_SPRING_DB_URL` and `STUDYCIRCLE_SPRING_DB_USER` if they differ from the defaults `jdbc:mysql://127.0.0.1:3306/studycircle_spring` and `studycircle_spring_app`. In the same PowerShell session, enter the MySQL app password and run:

```powershell
$env:STUDYCIRCLE_SPRING_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'MySQL app password' -AsSecureString)).Password
.\run-local.ps1 -UseExistingDatabase
```

With Maven installed, use `mvn package` and `java -jar target/studycircle-1.0.0.jar` to build and launch against the configured MySQL server on any supported OS.

## Demo with three students

1. Register **Diya**, sign in, and post a question about polymorphism with `java, oop, polymorphism`. Sign out.
2. Register **Kabir**, sign in, and save `java, oop` under **Helper topics**. Sign out.
3. Register **Aarav**, sign in, and post a question about inheritance with `java, oop, inheritance`. Diya appears as a study partner and Kabir appears as a volunteer helper. Both cover 2 of Aarav’s 3 tags, so both score **67%**.
4. Select both classmates, pick a future date and a meeting place, and create the session. Mark it as held as Aarav.
5. Log in as each student to give feedback. **Resolved** closes that student’s linked doubt. **Partly resolved** and **Still open** keep the doubt open. Volunteers can give feedback without closing anyone else’s doubt.

## Code map for your viva

| File | Role |
|---|---|
| `pom.xml` | Maven dependencies and the Spring Boot packaging plugin |
| `StudyCircleApplication.java` | Starts Spring Boot and embedded Tomcat |
| `WebController.java` | Spring MVC maps URLs using `@GetMapping` and `@PostMapping`. The controller passes data to templates. |
| `StudyCircleService.java` | Account validation, authorization checks, session rules, and `@Transactional` writes |
| `StudyCircleRepository.java` | SQL queries and writes through Spring JDBC’s `JdbcTemplate` |
| `Matching.java` | Java set intersection. The score is shared tags divided by original doubt tags, rounded to a percentage. |
| `Models.java` | Java records for students, doubts, matches, meetings, and feedback |
| `SecurityConfig.java` | Spring Security sign-in, session authentication, CSRF protection, and salted PBKDF2 password hashing |
| `templates/` and `static/css/` | Thymeleaf generates HTML from the controller’s data. CSS styles it in the browser. |
| `schema.sql` | Tables, foreign keys, and one-feedback-per-participant constraint |

In the viva, trace one action through the layers. **Post and find matches** sends a POST to the controller. The service validates the tags. The repository saves the doubt and tags in one transaction. The controller redirects to the matches page, where Java calculates coverage and Thymeleaf renders the results.

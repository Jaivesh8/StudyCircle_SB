# StudyCircle

StudyCircle is a peer learning web application built with Spring Boot and MySQL. Students can find classmates working on similar questions or volunteers who can explain a topic. After a study session, each participant can record which questions were resolved.

## Features

- Post a doubt with topic tags and browse open doubts.
- Find study partners with related questions and volunteers with relevant helper topics. Matches are ranked by how many of the original doubt’s tags they cover.
- Schedule a session for two to four participants, including the organizer.
- Submit individual feedback after the organizer marks the session as held. A **Resolved** response closes the responding student’s linked doubt.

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

## Example workflow

1. Register **Diya**, sign in, and post a question about polymorphism with `java, oop, polymorphism`. Sign out.
2. Register **Kabir**, sign in, and save `java, oop` under **Helper topics**. Sign out.
3. Register **Aarav**, sign in, and post a question about inheritance with `java, oop, inheritance`. Diya appears as a study partner and Kabir appears as a volunteer helper. Both cover 2 of Aarav’s 3 tags, so both score **67%**.
4. Select both classmates, pick a future date and a meeting place, and create the session. Mark it as held as Aarav.
5. Log in as each student to give feedback. **Resolved** closes that student’s linked doubt. **Partly resolved** and **Still open** keep the doubt open. Volunteers can give feedback without closing anyone else’s doubt.

## Architecture

Spring Boot runs the application on embedded Tomcat. Spring MVC routes browser requests to the controller, which passes data to Thymeleaf templates. The service applies the application’s rules, and the repository uses Spring JDBC to read and write MySQL records. Spring Security handles sign-in, sessions, and CSRF protection.

| File | Role |
|---|---|
| [`pom.xml`](pom.xml) | Maven dependencies and the Spring Boot packaging plugin |
| [`StudyCircleApplication.java`](src/main/java/org/studycircle/StudyCircleApplication.java) | Application entry point |
| [`WebController.java`](src/main/java/org/studycircle/WebController.java) | Route mappings, form handling, and view models |
| [`StudyCircleService.java`](src/main/java/org/studycircle/StudyCircleService.java) | Validation, session rules, and transactional writes |
| [`StudyCircleRepository.java`](src/main/java/org/studycircle/StudyCircleRepository.java) | Parameterized SQL and record mapping through `JdbcTemplate` |
| [`Matching.java`](src/main/java/org/studycircle/Matching.java) | Tag normalization and match ranking |
| [`Models.java`](src/main/java/org/studycircle/Models.java) | Java records for students, doubts, matches, sessions, and feedback |
| [`SecurityConfig.java`](src/main/java/org/studycircle/SecurityConfig.java) | Access rules and salted PBKDF2 password hashing |
| [`templates/`](src/main/resources/templates) and [`static/css/`](src/main/resources/static/css) | Server-rendered HTML and browser styles |
| [`schema.sql`](src/main/resources/schema.sql) | MySQL tables, relationships, and feedback constraints |

When a student posts a doubt, the service validates the input and the repository saves the doubt and its tags in one transaction. The controller then redirects to the matches page. Java calculates the tag overlap, and Thymeleaf renders the results.

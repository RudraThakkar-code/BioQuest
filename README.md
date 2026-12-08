# BioQuest

An independent GATE Biotechnology practice app built with Java, Spring Boot and vanilla JavaScript. The 2027 update brings a syllabus explorer, timed MCQ/MSQ/NAT practice, mistake review and a seven-day study planner.

## 30-second demo

![BioQuest walkthrough: select a timed engineering maths drill, answer a numerical question and review the worked correction.](docs/media/bioquest-demo.gif)

The walkthrough uses a sample attempt. It shows the answer entry and the worked explanation on the scorecard.

## Run locally

Use JDK 21. From the repository root on Windows, run `start-bioquest.bat`, then visit <http://localhost:8080>. On other platforms, run `javac BioQuestServer.java` followed by `java BioQuestServer`.

Run `mvn test` with Maven 3.9 or newer.

## Question data

The public branch includes the original practice bank. Official GATE papers are available from the [official archive](https://gate2026.iitg.ac.in/download.html). This branch does not redistribute the papers or the extracted past-question bank. The PYQ browser requires a separately supplied compatible data set under `data/questions/pyq/`. Local attempts, progress and backup files are not release assets.

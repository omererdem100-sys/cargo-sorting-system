# Automated Cargo Sorting System

A Java Swing desktop simulation of a parcel sorting center. Follow a parcel from intake to dispatch and see how queue order and vehicle capacity affect loading decisions.

Developed as a team project at Marmara University (Group 11). The interface is in Turkish.

## Run the demo

Install JDK 17 or later and Apache Maven. From the directory containing `pom.xml`, run

```sh
mvn compile exec:java "-Dexec.args=--demo"
```

The demo starts the conveyor with sample parcels in a temporary workspace. Try this sequence in **Kapılar ve sevkiyat**.

1. Wait for four parcels to be sorted. Select vehicle **06 KRG 01** and load **A-101** using **FIFO yükle (1)**.
2. The 12 kg parcel leaves 8 kg of capacity. Try loading **A-102**. It weighs 10 kg, so it stays at the front of the queue.
3. Choose **Otomatik yükle** to find another vehicle. Dispatch the load and inspect its history under **Kargo takip ve etiket**.

For a persistent session, run `mvn compile exec:java`. Create a local administrator account on first launch. The application saves JSON files under `kargo-merkezi-data` in the user's home directory.

## Tests

```sh
mvn test
mvn compile exec:java "-Dexec.args=--check"
```

The first command runs the JUnit suite. The second runs a workflow check with temporary data.

## Source guide

Under `src/main/java/com/kargo`, start with `ui/SwingMain.java` for startup, `service/` for sorting and queues, `shipping/` for vehicle selection and loading constraints, and `storage/` for JSON persistence. The sample input file is `ornek_koliler.csv`.

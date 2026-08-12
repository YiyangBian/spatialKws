# SpatialKeywords

This repository contains the Java implementation for spatial keyword indexing and query processing experiments.

## Contents

- `src/main/java/STOPKU/indexing`: POWER/STOPKU indexing code.
- `src/main/java/STOPKU/Query`: query processors, batch processing, and in-memory access abstractions.
- `src/main/java/STOPKU/disk`: serialization and disk access helpers.
- `src/main/java/ILQ`: ILQ baseline indexing and query processing code.
- `pom.xml`: Maven build configuration for Java 11.
- `words.txt` and `stopwords_en.txt`: vocabulary and stopword resources used by preprocessing.

## Requirements

- JDK 11 or newer
- Maven 3.6 or newer

## Build

```bash
mvn -DskipTests package
```

## Data And Generated Indexes

The full experimental workspace may include large local artifacts under:

- `pdata/`: preprocessed tweet and keyword workload files.
- `src/main/java/STOPKU/indexing*mc*/`: generated STOPKU/POWER index files.
- `SQB-index/`: generated ILQ index files, when using the ILQ baseline.

These artifacts are intentionally excluded from normal Git tracking because they are generated data, contain hundreds of thousands of files, and include files larger than GitHub's regular 100 MiB file limit. Keep them in the same relative locations when reproducing experiments locally.

The preprocessed `pdata/` dataset archive is available on Google Drive:

https://drive.google.com/file/d/1kulZcxIxZtfi_JpOSWMGOHc_y6MxZlvh/view?usp=sharing

Archive details:

- File name: `pdata.zip`
- Size: approximately 899 MiB
- SHA-256: `6dfc35e4a8e5d68d7da288817f3f2f0a1ac13b0f4e9b257494df2372788e7e91`

Download and extract the archive at the repository root so that the project contains `pdata/`.

The STOPKU index base path can be overridden with:

```bash
-Dstopku.index.base=/path/to/indexing-prefix
```

The ILQ index output path can be overridden with:

```bash
-Dilq.index.root=/path/to/SQB-index
```

## Main Entry Points

- `STOPKU.indexing.Preprocess`: preprocess raw data into the `pdata/` layout.
- `STOPKU.indexing.BulkLoading`: build indexes and run parameterized query experiments.
- `STOPKU.Query.BatchProcessor`: run grouped batch query experiments.
- `ILQ.Indexing`: build and query the ILQ baseline index.

## Citation

If you use this code, cite the associated paper and this repository. A `CITATION.cff` file is included for repository-level citation metadata.

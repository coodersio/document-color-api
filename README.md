# Document Color API

Spring Boot service for PDF color conversion and related ICC profile handling.

## Overview

The service exposes HTTP endpoints for document color processing, color value conversion, ICC profile metadata, and source/version disclosure.

Primary endpoint groups:

- `/api/pdf/cpm/*`
- `/api/pdf/color/*`
- `/api/pdf/icc/*`
- `/api/pdf/health`
- `/api/pdf/version`
- `/api/pdf/source`

## Requirements

- Java 17
- Maven
- Ghostscript
- iText Core, resolved through Maven

Runtime behavior depends on the available ICC profiles and Ghostscript installation.

## Build

```bash
mvn -DskipTests package
```

## Configuration

Common runtime settings are provided through environment variables:

- `ICC_PROFILES_DIR`
- `CUSTOM_ICC_DIR`
- `DOCUMENT_COLOR_TEMP_DIR`
- `DOCUMENT_SOURCE`
- `DOCUMENT_VERSION`
- `DOCUMENT_COMMIT`
- `DOCUMENT_TAG`
- `DOCUMENT_IMAGE_DIGEST`
- `DOCUMENT_LICENSE`

## License

AGPL-3.0. See `LICENSE`.

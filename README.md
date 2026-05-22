# Document Color API

Spring Boot API for PDF color conversion and document color preparation workflows.

## Features

- PDF conversion endpoint with CMYK replacement, spot color, overprint, output intent, PDF box, and smooth background support.
- RGBA to CMYK conversion endpoint for UI color mapping.
- CMYK preview generation with configurable ICC profile and image size.
- ICC profile listing and custom ICC upload support.
- Health, version, and source metadata endpoints for open-source distribution.

## Requirements

- Java 17
- Maven 3.6+
- Ghostscript available as `gs`

## Build

```bash
mvn -DskipTests compile
```

To package a runnable jar:

```bash
mvn -DskipTests package
```

## Runtime Configuration

The API is served under `/api` by default.

Key environment variables:

- `ICC_PROFILES_DIR`: directory containing bundled ICC profiles. Defaults to `./icc`.
- `CUSTOM_ICC_DIR`: directory for uploaded custom ICC files. Defaults to `${ICC_PROFILES_DIR}/custom`.
- `DOCUMENT_COLOR_TEMP_DIR`: request workspace base directory. Defaults to the JVM temp directory.
- `DOCUMENT_SOURCE`, `DOCUMENT_VERSION`, `DOCUMENT_COMMIT`, `DOCUMENT_TAG`, `DOCUMENT_IMAGE_DIGEST`, `DOCUMENT_LICENSE`: metadata returned by `/api/pdf/version` and `/api/pdf/source`.

## Endpoints

- `GET /api/pdf/health`
- `GET /api/pdf/version`
- `GET /api/pdf/source`
- `POST /api/pdf/cpm/multi-color-enhanced-conversion`
- `POST /api/pdf/cpm/multi-color-enhanced-conversion-smooth-bg`
- `POST /api/pdf/color/convert-rgba-to-cmyk`
- `POST /api/pdf/color/cmyk-preview`
- `GET /api/pdf/color/icc-profiles`
- `GET /api/pdf/color/icc-profiles/{profileName}`
- `POST /api/pdf/icc/upload`
- `GET /api/pdf/icc/custom-files`
- `DELETE /api/pdf/icc/custom-files/{fileId}`

## ICC Profile Keys

Bundled profile keys include:

- `fogra51`, `pso-coated-v3`
- `fogra39`, `coated-fogra39`
- `fogra59`, `eci-cmyk-v2`
- `iso-coated-v2`, `iso-coated-v2-300`
- `us-web-coated`, `us-web-coated-swop`
- `japan-color-2011`, `japan-color`, `japan-color-2003-web`, `japan-color-2001-uncoated`, `japan-color-2002-newspaper`
- `custom:{fileId}` or `customIccFileId={fileId}`

## License

This project is licensed under AGPL-3.0. See `LICENSE`.

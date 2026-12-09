# Error Codes (Deterministic Contract)

This registry lists error codes used by the current local library API.

## Authentication / Sessions

- `authentication_required`: A valid local account session is required.
- `credentials_invalid`: Username or password is incorrect.
- `admin_required`: The operation requires administrator permissions.
- `collection_owner_required`: Only a collection owner can change sharing.
- `session_not_found`: An active session owned by the account was not found.
- `https_required`: Remote mode requires HTTPS.

## Streaming

- `invalid_video_id`: Track id format invalid.
- `song_not_found`: Track entry or file not found.
- `file_not_found`: File missing on disk.
- `range_invalid`: Invalid or unsatisfiable HTTP range.

## Local audio import

- `import_files_required`: No audio files were provided.
- `audio_format_unsupported`: File extension is not a supported audio format.
- `audio_unreadable`: Audio metadata/parser could not read the file.
- `import_too_large`: Per-file or per-batch upload limit was exceeded.

## Playlist / Song Mutations

- `playlist_not_found`: Playlist does not exist.
- `missing_name`: Name field missing or empty.
- `missing_update_fields`: No valid update fields were provided.
- `invalid_video_ids`: `video_ids` must be a list.
- `invalid_video_order`: Reorder payload is not a permutation of the current playlist.
- `invalid_remove_mode`: Invalid remove mode.
- `invalid_title_override`: Invalid `title_override` payload type.
- `invalid_favorite_value`: Invalid favorite payload type.
- `invalid_clean_mode`: Invalid title clean mode.

## Backup / Restore

- `backup_file_required`: Missing `backup_file`.
- `backup_file_invalid`: Invalid backup filename or path input.
- `backup_not_found`: Backup file does not exist.
- `backup_invalid_json`: Backup JSON parsing failed.
- `backup_invalid_shape`: Backup payload shape invalid.

## Generic

- `validation_error`: Request validation failed.
- `http_error`: Generic mapped HTTP exception.

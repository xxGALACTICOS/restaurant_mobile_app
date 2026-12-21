# Database bootstrap

Use 000_baseline.sql only to create the current 3yadty schema in a brand-new, empty Supabase project.

Do not run it against an existing database. It is a consolidated snapshot, not an incremental upgrade.

The archive directory preserves the older hand-maintained SQL scripts and the incomplete local Supabase migration set for audit/reference. Do not execute archived files individually.

The existing Supabase project's applied migration history was not changed. Its remote history remains intact. If Supabase CLI migration workflows are introduced later, first pull the remote schema and reconcile the remote migration history with the baseline; do not run db push against the old history as-is.
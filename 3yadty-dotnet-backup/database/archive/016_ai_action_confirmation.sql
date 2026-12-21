ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "PendingActionJson" text NULL;

ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "PendingActionExpiresAt" timestamptz NULL;

CREATE INDEX IF NOT EXISTS "IX_AiConversations_Owner_PendingActionExpiresAt"
    ON public."AiConversations" ("OwnerAuthUserId", "PendingActionExpiresAt")
    WHERE "PendingActionJson" IS NOT NULL;
ALTER TABLE public."AiConversations"
    ADD COLUMN IF NOT EXISTS "AssistantType" text NOT NULL DEFAULT 'Patient';

ALTER TABLE public."AiConversations"
    DROP CONSTRAINT IF EXISTS "CK_AiConversations_AssistantType";

ALTER TABLE public."AiConversations"
    ADD CONSTRAINT "CK_AiConversations_AssistantType"
    CHECK ("AssistantType" IN ('Patient', 'Clinic'));

CREATE INDEX IF NOT EXISTS "IX_AiConversations_Owner_Assistant_Created"
    ON public."AiConversations" ("OwnerAuthUserId", "AssistantType", "CreatedAt" DESC);

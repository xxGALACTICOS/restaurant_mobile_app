-- Patient profile image storage. Objects are uploaded with the patient's Supabase access token.
INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('patient-images', 'patient-images', true, 5242880, ARRAY['image/jpeg','image/png','image/webp'])
ON CONFLICT (id) DO UPDATE
SET public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS "patient_images_insert_owner" ON storage.objects;
DROP POLICY IF EXISTS "patient_images_update_owner" ON storage.objects;
DROP POLICY IF EXISTS "patient_images_delete_owner" ON storage.objects;

CREATE POLICY "patient_images_insert_owner"
ON storage.objects FOR INSERT TO authenticated
WITH CHECK (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "patient_images_update_owner"
ON storage.objects FOR UPDATE TO authenticated
USING (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text)
WITH CHECK (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "patient_images_delete_owner"
ON storage.objects FOR DELETE TO authenticated
USING (bucket_id = 'patient-images' AND (storage.foldername(name))[1] = auth.uid()::text);

ALTER TABLE public."Patients"
ADD COLUMN IF NOT EXISTS "ImageUrl" text;

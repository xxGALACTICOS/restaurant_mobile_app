ALTER TABLE public."Clinics" ADD COLUMN IF NOT EXISTS "ImageUrl" text;

INSERT INTO storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
VALUES ('clinic-images', 'clinic-images', true, 5242880, ARRAY['image/jpeg','image/png','image/webp'])
ON CONFLICT (id) DO UPDATE
SET public = EXCLUDED.public,
    file_size_limit = EXCLUDED.file_size_limit,
    allowed_mime_types = EXCLUDED.allowed_mime_types;

DROP POLICY IF EXISTS "clinic_images_insert_owner" ON storage.objects;
DROP POLICY IF EXISTS "clinic_images_update_owner" ON storage.objects;
DROP POLICY IF EXISTS "clinic_images_delete_owner" ON storage.objects;

CREATE POLICY "clinic_images_insert_owner"
ON storage.objects FOR INSERT TO authenticated
WITH CHECK (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "clinic_images_update_owner"
ON storage.objects FOR UPDATE TO authenticated
USING (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text)
WITH CHECK (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

CREATE POLICY "clinic_images_delete_owner"
ON storage.objects FOR DELETE TO authenticated
USING (bucket_id = 'clinic-images' AND (storage.foldername(name))[1] = auth.uid()::text);

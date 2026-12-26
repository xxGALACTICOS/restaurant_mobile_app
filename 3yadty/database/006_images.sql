-- Staging only. Existing owner policies come from the 3yadty baseline.
begin;
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values ('clinic-images','clinic-images',false,2097152,array['image/jpeg']),
       ('patient-avatars','patient-avatars',false,2097152,array['image/jpeg'])
on conflict(id) do nothing;

do $$
begin
  if exists(select from storage.buckets where id in ('clinic-images','patient-avatars') and public)
    then raise exception 'Existing image bucket is public. Check settings first.'; end if;
  if (select count(*) from pg_policies where schemaname='storage' and tablename='objects'
      and policyname in ('clinic_images_owner_insert','patient_avatars_owner_insert','images_owner_read','images_owner_delete')) <> 4
    then raise exception 'Expected staging image owner policies'; end if;
  if not exists(select from pg_policies where schemaname='storage' and tablename='objects'
      and policyname='directory_clinic_photo_read') then
    create policy directory_clinic_photo_read on storage.objects for select to authenticated
      using (bucket_id='clinic-images' and exists (
        select 1 from public.clinics c where c.image_path=storage.objects.name
        and c.owner_id::text=(storage.foldername(storage.objects.name))[1]
      ));
  end if;
end $$;
commit;
select id, public as is_public from storage.buckets where id in ('clinic-images','patient-avatars');

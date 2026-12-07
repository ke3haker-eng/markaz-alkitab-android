-- =====================================================================
-- لوحة متابعة التخزين السحابي لمالك التطبيق (masool فقط)
-- آمن ويمكن إعادة تشغيله (متوافق مع uuid و text)
-- =====================================================================

create or replace function public.masool_storage_stats(p_token text)
returns jsonb
language plpgsql
security definer
set search_path = public, extensions, pg_temp
as $$
declare
  c public.users;
  v_total_bytes bigint := 0;
  v_quota_bytes bigint := 524288000; -- 500 MB
  v_media_table_bytes bigint := 0;
  v_chat_table_bytes bigint := 0;
  v_records_table_bytes bigint := 0;
  v_centers jsonb := '[]'::jsonb;
begin
  c := public._app_auth(p_token);
  if c.id is null or c.role::text <> 'masool' then
    return jsonb_build_object('ok', false, 'error', 'forbidden');
  end if;

  v_total_bytes := pg_database_size(current_database());

  if to_regclass('public.chat_media_chunks') is not null then
    v_media_table_bytes := v_media_table_bytes + pg_total_relation_size('public.chat_media_chunks');
  end if;
  if to_regclass('public.chat_media') is not null then
    v_media_table_bytes := v_media_table_bytes + pg_total_relation_size('public.chat_media');
  end if;
  if to_regclass('public.student_chat') is not null then
    v_chat_table_bytes := pg_total_relation_size('public.student_chat');
  end if;
  if to_regclass('public.records') is not null then
    v_records_table_bytes := pg_total_relation_size('public.records');
  end if;

  select coalesce(jsonb_agg(row_obj order by (row_obj->>'total_bytes')::bigint desc), '[]'::jsonb)
  into v_centers
  from (
    select jsonb_build_object(
      'id', ct.id::text,
      'name', ct.name,
      'manager_name', ct.manager_name,
      'status', ct.status,
      'students_count', (
        select count(*)::int
        from public.students st
        join public.halaqat hq on hq.id::text = st.halaqa_id::text
        where hq.center_id::text = ct.id::text
      ),
      'media_count', (
        select count(*)::int
        from public.chat_media cm
        where cm.center_id::text = ct.id::text
      ),
      'media_bytes', coalesce((
        select sum(octet_length(cmc.data))::bigint
        from public.chat_media cm
        join public.chat_media_chunks cmc on cmc.media_id::text = cm.id::text
        where cm.center_id::text = ct.id::text
      ), 0),
      'chat_count', (
        select count(*)::int
        from public.student_chat sc
        where sc.center_id::text = ct.id::text
      ),
      'chat_bytes', coalesce((
        select sum(octet_length(coalesce(sc.body, '')) + 160)::bigint
        from public.student_chat sc
        where sc.center_id::text = ct.id::text
      ), 0),
      'records_count', (
        select count(*)::int
        from public.records rec
        join public.halaqat hq on hq.id::text = rec.halaqa_id::text
        where hq.center_id::text = ct.id::text
      ),
      'records_bytes', coalesce((
        select sum(pg_column_size(rec.*))::bigint
        from public.records rec
        join public.halaqat hq on hq.id::text = rec.halaqa_id::text
        where hq.center_id::text = ct.id::text
      ), 0),
      'total_bytes', (
        coalesce((
          select sum(octet_length(cmc.data))::bigint
          from public.chat_media cm
          join public.chat_media_chunks cmc on cmc.media_id::text = cm.id::text
          where cm.center_id::text = ct.id::text
        ), 0)
        + coalesce((
          select sum(octet_length(coalesce(sc.body, '')) + 160)::bigint
          from public.student_chat sc
          where sc.center_id::text = ct.id::text
        ), 0)
        + coalesce((
          select sum(pg_column_size(rec.*))::bigint
          from public.records rec
          join public.halaqat hq on hq.id::text = rec.halaqa_id::text
          where hq.center_id::text = ct.id::text
        ), 0)
      )
    ) as row_obj
    from public.centers ct
  ) sub;

  return jsonb_build_object(
    'ok', true,
    'total_bytes', v_total_bytes,
    'quota_bytes', v_quota_bytes,
    'media_table_bytes', v_media_table_bytes,
    'chat_table_bytes', v_chat_table_bytes,
    'records_table_bytes', v_records_table_bytes,
    'centers', v_centers
  );
exception when others then
  return jsonb_build_object('ok', false, 'error', SQLERRM);
end $$;

grant execute on function public.masool_storage_stats(text) to anon, authenticated;
notify pgrst, 'reload schema';

select 'تم تحديث دالة التخزين بنجاح' as status;

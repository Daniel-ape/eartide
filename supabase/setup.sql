-- Eartide: the whole database in one file.
-- Supabase > SQL Editor > New query > paste everything > Run. Safe to run again.


-- ===== schema =====
-- Eartide – databas för poddkatalogen
-- Kör hela filen i Supabase: SQL Editor → New query → klistra in → Run.

-- Poddarna som admin har lagt till (alla användare ser dessa)
create table if not exists public.podcasts (
  id          uuid primary key default gen_random_uuid(),
  feed_url    text not null unique,
  title       text not null,
  author      text not null default '',
  artwork_url text,
  category    text,
  summary     text,
  sort_order  integer not null default 0,
  created_at  timestamptz not null default now()
);

-- Vilka konton som är admin
create table if not exists public.admins (
  user_id uuid primary key references auth.users (id) on delete cascade
);

-- Hjälpfunktion: är den inloggade användaren admin?
create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (select 1 from public.admins where user_id = auth.uid());
$$;

-- Säkerhetsregler: alla får läsa poddarna, bara admin får ändra
alter table public.podcasts enable row level security;
alter table public.admins   enable row level security;

drop policy if exists "Alla kan läsa poddar"     on public.podcasts;
drop policy if exists "Admin kan lägga till"      on public.podcasts;
drop policy if exists "Admin kan ändra"           on public.podcasts;
drop policy if exists "Admin kan ta bort"         on public.podcasts;
drop policy if exists "Se sin egen admin-rad"     on public.admins;

create policy "Alla kan läsa poddar" on public.podcasts
  for select using (true);

create policy "Admin kan lägga till" on public.podcasts
  for insert with check (public.is_admin());

create policy "Admin kan ändra" on public.podcasts
  for update using (public.is_admin()) with check (public.is_admin());

create policy "Admin kan ta bort" on public.podcasts
  for delete using (public.is_admin());

-- Ett konto kan bara se om det själv är admin (ingen kan läsa listan över admins)
create policy "Se sin egen admin-rad" on public.admins
  for select using (user_id = auth.uid());

-- Ingen policy för insert/update/delete på admins:
-- admins läggs bara till här i SQL Editor, aldrig från appen.



-- ===== admin-v2 =====
-- Eartide – fler admin-funktioner (utvalda poddar, meddelande till alla, hantera admins)
-- Kör hela filen EN gång i Supabase: SQL Editor → New query → klistra in → Run.
-- Det går bra att köra den igen, den förstör inget.

-- 1. Utvalda poddar ---------------------------------------------------------
alter table public.podcasts add column if not exists featured boolean not null default false;

-- 2. Meddelande till alla (en enda rad) -----------------------------------
create table if not exists public.announcement (
  id         int primary key default 1 check (id = 1),
  message    text not null default '',
  active     boolean not null default false,
  updated_at timestamptz not null default now()
);
insert into public.announcement (id) values (1) on conflict (id) do nothing;

alter table public.announcement enable row level security;
drop policy if exists "Alla kan läsa meddelandet" on public.announcement;
drop policy if exists "Admin kan ändra meddelandet" on public.announcement;
create policy "Alla kan läsa meddelandet" on public.announcement
  for select using (true);
create policy "Admin kan ändra meddelandet" on public.announcement
  for update using (public.is_admin()) with check (public.is_admin());

-- 3. Hantera admins från appen ---------------------------------------------
-- Bara den som redan är admin kan se, lägga till eller ta bort admins.

create or replace function public.admin_list()
returns table (user_id uuid, email text)
language plpgsql stable security definer set search_path = public
as $$
begin
  if not public.is_admin() then raise exception 'Bara admin får se listan'; end if;
  return query select a.user_id, u.email::text from public.admins a join auth.users u on u.id = a.user_id order by u.email;
end $$;

create or replace function public.admin_add(p_email text)
returns void
language plpgsql security definer set search_path = public
as $$
declare uid uuid;
begin
  if not public.is_admin() then raise exception 'Bara admin får lägga till admins'; end if;
  select id into uid from auth.users where lower(email) = lower(trim(p_email));
  if uid is null then raise exception 'Det finns inget konto med e-posten %', p_email; end if;
  insert into public.admins (user_id) values (uid) on conflict do nothing;
end $$;

create or replace function public.admin_remove(p_user uuid)
returns void
language plpgsql security definer set search_path = public
as $$
begin
  if not public.is_admin() then raise exception 'Bara admin får ta bort admins'; end if;
  if p_user = auth.uid() then raise exception 'Du kan inte ta bort dig själv'; end if;
  delete from public.admins where user_id = p_user;
end $$;

revoke all on function public.admin_list() from public, anon;
revoke all on function public.admin_add(text) from public, anon;
revoke all on function public.admin_remove(uuid) from public, anon;
grant execute on function public.admin_list() to authenticated;
grant execute on function public.admin_add(text) to authenticated;
grant execute on function public.admin_remove(uuid) to authenticated;


-- ===== ljudbocker =====
-- Ljudböcker i Eartide
-- Kör den här filen en gång i Supabase: SQL Editor → New query → klistra in → Run.
-- Lägger till kolumnen "kind" i podcasts: 'podcast' (standard) eller 'audiobook'.

alter table public.podcasts
  add column if not exists kind text not null default 'podcast';

alter table public.podcasts
  drop constraint if exists podcasts_kind_check;
alter table public.podcasts
  add constraint podcasts_kind_check check (kind in ('podcast', 'audiobook'));

create index if not exists podcasts_kind_idx on public.podcasts (kind);

-- Säg åt API:t att läsa in den nya kolumnen direkt
notify pgrst, 'reload schema';


-- ===== sprak =====
-- Språk för poddar och ljudböcker i Eartide (sv, fi, en). Tomt = appen gissar själv.
-- Kör den här filen en gång i Supabase: SQL Editor → New query → klistra in → Run.

alter table public.podcasts
  add column if not exists language text;

notify pgrst, 'reload schema';


-- ===== admin-v3 =====
-- Fler adminfunktioner i Eartide: dölja poddar/ljudböcker och ändra ordning
-- Kör den här filen en gång i Supabase: SQL Editor → New query → klistra in → Run.

-- Dold = finns kvar i databasen men visas inte i appen (bara admin ser den)
alter table public.podcasts
  add column if not exists hidden boolean not null default false;

-- Sätter ordningen på en gång: första id:t i listan hamnar överst
create or replace function public.admin_set_order(p_ids uuid[])
returns void
language plpgsql security definer set search_path = public
as $$
begin
  if not public.is_admin() then raise exception 'Bara admin får ändra ordningen'; end if;
  update public.podcasts p
     set sort_order = o.pos
    from unnest(p_ids) with ordinality as o(id, pos)
   where p.id = o.id;
end $$;

revoke all on function public.admin_set_order(uuid[]) from public, anon;
grant execute on function public.admin_set_order(uuid[]) to authenticated;

-- Säg åt API:t att läsa in ändringarna direkt
notify pgrst, 'reload schema';


-- ===== papperskorg =====
-- Papperskorg för Eartide: "Ta bort" i adminpanelen lägger poddar och ljudböcker här i stället för att radera dem.
-- De syns inte i appen, men kan återställas från Adminpanelen → Papperskorg.
-- Kör den här filen en gång i Supabase: SQL Editor → New query → klistra in → Run.

alter table public.podcasts
  add column if not exists deleted_at timestamptz;

-- Skydd: en podd kan bara raderas på riktigt om den redan ligger i papperskorgen.
-- Då kan inget (inte heller ett felaktigt knapptryck) radera en podd direkt.
create or replace function public.podcasts_only_delete_from_trash()
returns trigger
language plpgsql
as $$
begin
  if old.deleted_at is null then
    raise exception 'Lägg den i papperskorgen först (deleted_at).';
  end if;
  return old;
end;
$$;

drop trigger if exists podcasts_only_delete_from_trash on public.podcasts;
create trigger podcasts_only_delete_from_trash
  before delete on public.podcasts
  for each row execute function public.podcasts_only_delete_from_trash();

notify pgrst, 'reload schema';

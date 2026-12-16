-- Run after you have created your user under Authentication > Users. Change the email first.
insert into public.admins (user_id)
select id from auth.users where email = 'YOUR-EMAIL@example.com'
on conflict do nothing;

-- Rôle PostgreSQL en lecture seule pour le serveur MCP (tools/pg-mcp/PgReadOnlyMcp.java).
-- C'est la vraie garantie de lecture seule : ce rôle ne peut que lire (SELECT).
--
-- À lancer une seule fois, en superutilisateur, sur la base taskdb :
--   & "C:\Program Files\PostgreSQL\19\bin\psql.exe" -U postgres -p 5432 -d taskdb -f tools/pg-mcp/create-readonly-role.sql
-- psql demandera ensuite le mot de passe du nouveau rôle (rien n'est écrit dans ce fichier).

\set ON_ERROR_STOP on

CREATE ROLE task_readonly LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
ALTER ROLE task_readonly SET default_transaction_read_only = on;

GRANT CONNECT ON DATABASE taskdb TO task_readonly;
GRANT USAGE ON SCHEMA public TO task_readonly;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO task_readonly;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA public TO task_readonly;

-- Tables créées plus tard par postgres (Hibernate, Flyway) : lisibles aussi.
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public GRANT SELECT ON TABLES TO task_readonly;
ALTER DEFAULT PRIVILEGES FOR ROLE postgres IN SCHEMA public GRANT SELECT ON SEQUENCES TO task_readonly;

\password task_readonly

-- Run as SYSDBA. The static role needs a local user inside the PDB.
ALTER SESSION SET CONTAINER=FREEPDB1;
CREATE USER APP_STATIC IDENTIFIED BY "ChangeMe_123";   -- Vault replaces the password at once
GRANT CREATE SESSION TO APP_STATIC;
GRANT SELECT ON APP_SCHEMA.ORDERS TO APP_STATIC;       -- replace with your tables

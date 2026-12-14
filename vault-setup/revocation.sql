BEGIN
  FOR r IN (SELECT sid, serial# FROM v$session WHERE username = UPPER('{{name}}')) LOOP
    EXECUTE IMMEDIATE 'ALTER SYSTEM KILL SESSION ''' || r.sid || ',' || r.serial# || ''' IMMEDIATE';
  END LOOP;
  EXECUTE IMMEDIATE 'DROP USER {{name}} CASCADE';
END;

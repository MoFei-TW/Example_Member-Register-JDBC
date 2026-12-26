IF OBJECT_ID(N'dbo.member', N'U') IS NULL
CREATE TABLE dbo.member (
    id       INT           NOT NULL PRIMARY KEY,
    account  NVARCHAR(50)  NOT NULL UNIQUE,
    password NVARCHAR(255) NOT NULL,
    username NVARCHAR(50)  NOT NULL,
    email    NVARCHAR(100) NOT NULL,
    phone    NVARCHAR(20)  NOT NULL
);

IF COL_LENGTH(N'dbo.member', N'phone') IS NULL
ALTER TABLE dbo.member
ADD phone NVARCHAR(20) NOT NULL CONSTRAINT DF_member_phone DEFAULT N'';

UPDATE m
SET m.phone = SUBSTRING(m.phone, 1, 4) + N'-' + SUBSTRING(m.phone, 5, 3) + N'-' + SUBSTRING(m.phone, 8, 3)
FROM dbo.member m
WHERE m.phone LIKE N'09[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]'
  AND NOT EXISTS (
      SELECT 1
      FROM dbo.member existing
      WHERE existing.phone = SUBSTRING(m.phone, 1, 4) + N'-' + SUBSTRING(m.phone, 5, 3) + N'-' + SUBSTRING(m.phone, 8, 3)
  );

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE parent_object_id = OBJECT_ID(N'dbo.member') AND name = N'CK_member_phone_format'
)
AND NOT EXISTS (
    SELECT 1 FROM dbo.member
    WHERE phone <> N''
      AND phone NOT LIKE N'09[0-9][0-9]-[0-9][0-9][0-9]-[0-9][0-9][0-9]'
)
ALTER TABLE dbo.member
ADD CONSTRAINT CK_member_phone_format
CHECK (phone = N'' OR phone LIKE N'09[0-9][0-9]-[0-9][0-9][0-9]-[0-9][0-9][0-9]');

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.member') AND name = N'UQ_member_email'
)
AND NOT EXISTS (
    SELECT 1 FROM dbo.member GROUP BY email HAVING COUNT(*) > 1
)
CREATE UNIQUE NONCLUSTERED INDEX UQ_member_email ON dbo.member (email);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.member') AND name = N'UQ_member_phone'
)
AND NOT EXISTS (
    SELECT 1 FROM dbo.member WHERE phone <> N'' GROUP BY phone HAVING COUNT(*) > 1
)
CREATE UNIQUE NONCLUSTERED INDEX UQ_member_phone ON dbo.member (phone) WHERE phone <> N'';

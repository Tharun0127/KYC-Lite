-- ---------------------------------------------------------------------------
-- Sector risk reference data.
--
-- Score 5 covers the cash-intensive, value-transfer and export-controlled
-- sectors that carry the highest inherent money-laundering and sanctions risk.
-- Score 1 covers sectors with transparent supply chains and traceable flows.
--
-- Plain INSERT syntax only: the H2 test profile replays this exact file.
-- ---------------------------------------------------------------------------

-- Score 5 - highest inherent risk.
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('CRYPTO_VASP', 'Virtual asset service provider / crypto exchange', 5);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('MSB', 'Money service business / remittance', 5);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('GAMBLING', 'Casinos, betting and online gaming', 5);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('PRECIOUS_METALS', 'Precious metals, stones and bullion dealing', 5);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('DEFENCE', 'Defence contracting', 5);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('ARMS_TRADE', 'Arms brokering and munitions trade', 5);

-- Score 4 - elevated risk.
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('CORRESPONDENT_BANK', 'Correspondent and shell banking', 4);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('REAL_ESTATE', 'Real estate development and brokerage', 4);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('ART_ANTIQUES', 'Art, antiques and auction houses', 4);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('EXTRACTIVES', 'Oil, gas and mining extraction', 4);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('COMMODITY_TRADE', 'Physical commodity trading', 4);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('TRUST_CSP', 'Trust and company service provider', 4);

-- Score 3 - moderate risk.
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('CONSTRUCTION', 'Construction and civil engineering', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('HOSPITALITY', 'Hotels, restaurants and hospitality', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('LOGISTICS', 'Freight forwarding and logistics', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('PHARMA', 'Pharmaceuticals and life sciences', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('LEGAL_SERVICES', 'Legal and notarial services', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('ACCOUNTING', 'Accounting and audit practices', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('NON_PROFIT', 'Charities and non-profit organisations', 3);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('TELECOM', 'Telecommunications', 3);

-- Score 2 - low risk.
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('SOFTWARE', 'Software and IT services', 2);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('PROF_SERVICES', 'Management and engineering consultancy', 2);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('EDUCATION', 'Education and training providers', 2);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('HEALTHCARE', 'Healthcare and medical practices', 2);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('INSURANCE', 'General insurance underwriting and broking', 2);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('UTILITIES', 'Regulated utilities', 2);

-- Score 1 - lowest inherent risk.
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('RETAIL', 'Retail and wholesale distribution', 1);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('MANUFACTURING', 'Industrial manufacturing', 1);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('AGRICULTURE', 'Agriculture, forestry and fishing', 1);
INSERT INTO INDUSTRY_RISK (CODE, DESCRIPTION, RISK_SCORE) VALUES ('PUBLIC_SECTOR', 'Public sector and government bodies', 1);

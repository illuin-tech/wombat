-- The total of the power measured for a container over the sample's window, its parts being in data. Null when its
-- source measures none.
ALTER TABLE server_metrics ADD COLUMN power_watts DOUBLE PRECISION;

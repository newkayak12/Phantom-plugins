SELECT a b c, ) FROM t x y JOIN u ON u.id = x.id WHERE = 1 AND ORDER BY z;
SELECT * FROM t FORCE INDEX (i) JOIN u ON u.id = t.id;

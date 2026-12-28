import struct
import unittest
from sync import inventory

def number(n):
    return struct.pack("<I", n)

def field(s):
    return number(len(s)) + s

def item(path):
    return (field(b"baseName") + field(path) + field(b"prefixName") + field(b"")
            + field(b"suffixName") + field(b"") + field(b"relicName") + field(b""))

class SaveTest(unittest.TestCase):
    header = field(b"myPlayerName") + number(2) + "Jo".encode("utf-32-le")

    def test_locations_and_empty_slots(self):
        bag = field(b"tempBool") + number(0)
        gear = field(b"equipmentCtrlIOStreamVersion") + number(1)
        data = self.header + bag + item(b"A/B.dbr") + bag + item(b"C") + gear + item(b"") + item(b"D")
        self.assertEqual([r[:3] for r in inventory(data)],
                         [["Jo","Bag 1","a\\b.dbr"],["Jo","Bag 2","c"],["Jo","Equipped","d"]])

    def test_missing_header(self):
        with self.assertRaises(ValueError):
            inventory(b"")

class AttributeTest(unittest.TestCase):
    def test_bonus_and_resistance(self):
        from attributes import stats
        fields={"augmentMasteryName1":"earth","augmentMasteryLevel1":(1,),
                "augmentAllLevel":(2,),"defensiveFire":(8,11)}
        tags={"earthname":"Earth Mastery","defensefire":"{%.0f0}% Fire Resistance"}
        db={"earth":{"skillDisplayName":"EarthName"}}
        self.assertEqual(stats(fields,tags,db,2),
                         ["+1 to Earth Mastery","+2 to All Skills","11% Fire Resistance"])

    def test_duplicate_identity(self):
        from attributes import duplicates
        def row(owner,qty,relic,prefix):
            return ["Ring",owner,"Bag 1",qty,"","",relic,"ring",{},["ring",prefix,""]]
        rows=[row("A",2,"","Cold"),row("B",1,"Stone","Cold"),row("B",1,"","Hot")]
        duplicates(rows)
        self.assertEqual([r[9] for r in rows],[3,3,1])
        self.assertEqual(rows[0][10],rows[1][10])
        self.assertNotEqual(rows[0][10],rows[2][10])

    def test_retaliation_label(self):
        from attributes import stats
        tags={"retaliationdurationoffensiveability":"% Reduced Offensive Ability Retaliation"}
        self.assertEqual(stats({"retaliationSlowOffensiveAbilityMin":(40,)},tags,{}),
                         ["40% Reduced Offensive Ability Retaliation"])

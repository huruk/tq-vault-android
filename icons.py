"""Generate the original two-tone Android vector drawables used for item families."""
from pathlib import Path

art = {
"sword": ("M9,34 L32,6 42,5 41,15 14,39Z","M7,24 L24,41 M10,38 L5,43 M16,32 L38,10"),
"axe": ("M9,11 Q21,13 31,4 L44,17 Q41,29 29,30 L28,21 19,19 15,25Z","M6,42 L33,8 M30,26 Q38,24 41,17"),
"spear": ("M20,21 L29,6 43,4 40,17 26,26Z","M5,43 L38,10 M16,23 L25,32"),
"bow": ("M6,6 Q47,0 42,42 L36,31 Q35,14 17,12Z","M6,6 L42,42 M7,41 L40,8 M31,8 L40,8 40,17"),
"throw": ("M4,30 Q24,28 33,5 L43,13 Q35,36 4,30Z","M12,42 L39,8 M28,21 L39,28"),
"mace": ("M16,13 L28,4 40,8 44,20 35,32 24,28Z","M6,42 L25,23 M20,12 L36,28 M29,7 L41,19"),
"staff": ("M19,12 L26,18 35,16 36,7 43,13 41,23 28,29 17,21Z","M6,43 L27,22 M26,9 L29,5 32,9 29,13Z"),
"shield": ("M5,11 L24,4 43,11 Q44,33 24,44 Q4,33 5,11Z","M24,9 L24,38 M11,15 L24,10 37,15 M14,21 L34,21"),
"helmet": ("M6,29 L6,21 Q6,5 24,5 Q42,5 42,21 L42,29 33,42 30,28 36,23 26,25 24,36 21,25 12,23 18,28 15,42Z","M24,6 L24,18 M8,19 L24,16 40,19"),
"armor": ("M4,14 L11,5 18,6 Q24,19 30,6 L37,5 44,14 36,20 34,33 38,41 10,41 14,33 12,20Z","M12,17 L24,24 36,17 M24,24 L24,34 M14,34 L34,34"),
"boots": ("M12,6 L30,6 27,25 42,34 42,41 10,41 14,24Z","M13,13 L29,13 M13,22 L27,22 M11,36 L41,36"),
"cuff": ("M7,10 L33,5 40,38 17,43Z","M11,16 L34,11 M17,36 L38,31 M20,24 L24,17 30,22 26,29Z"),
"ring": ("M24,11 A16,16 0,1 1,23.9,11 M24,17 A10,10 0,1 0,24.1,17","M14,10 L19,5 29,5 34,10 24,20Z"),
"amulet": ("M24,18 L36,29 24,44 12,29Z","M6,5 Q24,38 42,5 M24,25 L28,30 24,36 20,30Z"),
"potion": ("M17,5 L31,5 29,18 Q48,31 33,42 L15,42 Q0,31 19,18Z","M15,11 L33,11 M13,28 Q22,22 35,28 M17,33 L19,36"),
"scroll": ("M8,7 L37,7 Q45,7 42,17 L36,17 34,36 Q34,42 28,42 L6,42 Q1,38 6,32 L10,32Z","M8,32 L27,32 Q25,39 31,41 M16,16 L30,16 M16,23 L26,23"),
"charm": ("M6,11 L15,5 40,9 Q39,36 9,43 Q24,28 19,17Z","M16,13 L38,17 M31,20 L26,29"),
"relic": ("M9,6 L32,4 41,14 36,40 12,44 5,31Z","M24,36 L24,12 15,22 32,19 24,28"),
"gem": ("M4,17 L14,6 34,6 44,17 24,43Z","M6,17 L42,17 M23,7 L15,17 24,41 33,17 25,7"),
}
out=Path(__file__).resolve().parent / "app/src/main/res/drawable"
out.mkdir(parents=True,exist_ok=True)
for key,(body,detail) in art.items():
    (out/("ic_"+key+".xml")).write_text(f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
 android:width="44dp" android:height="44dp" android:viewportWidth="48" android:viewportHeight="48">
 <path android:fillColor="#638486" android:strokeColor="#f5c778" android:strokeWidth="2" android:pathData="{body}"/>
 <path android:strokeColor="#ffdf9c" android:strokeWidth="2.6" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{detail}"/>
</vector>''')

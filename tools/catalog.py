"""Generate the offline recipe index from Hypixel public resource snapshots.
Pass the collections and items JSON paths, respectively. Run from repo root.
"""
import collections,json,sys,re
from pathlib import Path
index,unlocks,groups=collections.defaultdict(set),collections.defaultdict(set),{}
def norm(s):
    return re.sub('§.', '',s).strip().lower()
def read(path):
    doc=json.loads(Path(path).read_text())
    assert doc["success"]
    return doc
for row in read(sys.argv[2])["items"]:
    if row.get("name"):index[norm(row["name"])].add(row["id"])
for group in read(sys.argv[1])["collections"].values():
    for item in group["items"].values():
        name=item["name"]
        assert name not in groups
        groups[name]=[group["name"],item["maxTiers"]]
        for tier in item["tiers"]:
            for label in tier["unlocks"]:
                if not label.endswith(" Recipe"):continue
                if name=="Gemstone":
                    label=re.sub(r"^[\ue000-\uf8ff]\s*","",label)
                    label=label.replace(" Gemstone Dwarven Forge Recipe"," Gemstone Recipe")
                ids=index[norm(label[:-7])]
                if len(ids)==1:unlocks[next(iter(ids))].add((name,tier["tier"]))
mapping={k:next(iter(v)) for k,v in unlocks.items() if len(v)==1}
assert mapping['ENCHANTED_SPONGE']==('Sponge',3)
assert 'PRECURSOR_APPARATUS' not in unlocks
for grade,level in [("FLAWED",2),("FINE",5),("FLAWLESS",9),("PERFECT",10)]:
    assert sum(v==("Gemstone",level) and k.startswith(grade+"_") and k.endswith("_GEM") for k,v in mapping.items())==12
print(len(groups),len(mapping))
Path("src/main/resources/rf-collections.json").write_text(json.dumps(dict(groups=groups,recipes=mapping),indent=1,sort_keys=True)+'\n')

"""Use the public item resource for grouping only. Use requirements don't prove crafting access."""
import json,sys
from pathlib import Path
items=json.load(open(sys.argv[1]))['items']
ids={item['id'] for item in items if any(r['type']=='SLAYER' for r in item.get('requirements',[]))}
ids.update('REVENANT_VISCERA TARANTULA_SILK GOLDEN_TOOTH NULL_OVOID MOLTEN_POWDER CRYSTALLIZED_HEART REVIVED_HEART'.split())
Path('src/main/resources/rf-slayers.txt').write_text('\n'.join(sorted(ids))+'\n')
# Menu rewards use display names, which can differ from their item IDs.
import re
names={r['id']:re.sub('§.', '', r['name']).strip() for r in items if r['id'] in ids and not r['id'].startswith('STARRED_')}
Path('src/main/resources/rf-slayer-names.json').write_text(json.dumps(names,sort_keys=True,indent=1)+'\n')

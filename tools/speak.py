"""Writes down how the narrator pronounces her lines: tools/speech.txt. Then tools/Voice.java makes the sound.

Run both again after a change in voice/lines.json:
  uv venv -p 3.12 v && uv pip install -p v/bin/python 'misaki[en]' 'torch<2.9' pip && v/bin/python -m spacy download en_core_web_sm
  v/bin/python tools/speak.py && jbang tools/Voice.java
"""
import json, re
from pathlib import Path
from misaki import en

HERE = Path(__file__).parent
# German names, in the alphabet of the speech network
NAMES = {'Mattighofen': 'mˈɑtɪkhˌOfən', 'Wening': 'vˈAnɪŋ', 'Schalchen': 'ʃˈɑlkən', 'Kuchler': 'kˈuklɚ', 'Joachim': 'jˈOɑkɪm', 'Ortenburg': 'ˈɔɹtənbˌʊɹk',
         'Günzhofer': 'ɡˈʊntshˌOfɚ', 'Hofwirt': 'hˈOf vˌɪɹt', 'Vogl': 'fˈOɡəl', 'Ludwig': 'lˈudvɪɡ', 'pewterer’s': 'pjˈuTəɹɚz'}
YEARS = {'1721': 'seventeen twenty-one', '1379': 'thirteen seventy-nine', '1438': 'fourteen thirty-eight', '1551': 'fifteen fifty-one', '1799': 'seventeen ninety-nine',
         '2013': 'twenty thirteen', '1750': 'seventeen fifty', '1827': 'eighteen twenty-seven', '1868': 'eighteen sixty-eight', '1906': 'nineteen oh six', '1905': 'nineteen oh five', '1985': 'nineteen eighty-five'}
g2p = en.G2P(trf=False, british=False, fallback=None)


def sound(text):
    for word, said in YEARS.items():
        text = text.replace(word, said)
    for name, said in NAMES.items():
        text = text.replace(name, f'[{name}](/{said.replace("ɚ", "əɹ")}/)')
    said, tokens = g2p(text)
    missing = [t.text for t in tokens if not t.phonemes and t.text.strip()]
    assert not missing and '❓' not in said, (text, missing)
    return said.strip()


out = []
for line in json.loads((HERE / '../src/main/resources/META-INF/resources/voice/lines.json').read_text()):
    said, breath = [], ''
    for sentence in re.split(r'(?<=[.!?]) ', line['text']):
        s = sound(sentence)
        if breath and len(breath) + len(s) > 190:
            said.append(breath)
            breath = ''
        breath = (breath + ' ' + s).strip()
    out.append(f"{line['id']}|{'¦'.join(said + [breath])}")
(HERE / 'speech.txt').write_text('\n'.join(out) + '\n')
print('\n'.join(out))

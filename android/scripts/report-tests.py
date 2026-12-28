# Prints JUnit XML failures as GitHub check annotations so build logs are readable without admin rights.
import glob
import xml.etree.ElementTree as ET

for f in glob.glob('app/build/test-results/testDebugUnitTest/*.xml'):
    try:
        root = ET.parse(f).getroot()
    except Exception:
        continue
    for tc in root.iter('testcase'):
        for fail in list(tc.findall('failure')) + list(tc.findall('error')):
            text = (fail.get('message') or '') + '\n' + (fail.text or '')
            lines = [l.strip() for l in text.splitlines() if l.strip()][:14]
            for l in lines:
                l = l.replace('%', '%25')[:1500]
                print("::error title=%s::%s" % (tc.get('name'), l))

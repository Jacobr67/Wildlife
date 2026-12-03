"""Downloads the CC0 field recordings used by Wildlife 2.0.0 from Wikimedia Commons and records their licence data
(checked through the Commons API at download time) in SOURCES.json. Only files whose licence reads CC0 are kept.
Usage: python3 fetch.py"""
import json,urllib.parse,urllib.request,os,re
UA={'User-Agent':'EdenModsBuild/1.0 (sound licence check)'}
FILES=['Cow in Antefasy.wav','618483 foleyhaven piglet-squeal-01.flac']
def api(params):
    u='https://commons.wikimedia.org/w/api.php?'+urllib.parse.urlencode(dict(params,format='json'))
    return json.load(urllib.request.urlopen(urllib.request.Request(u,headers=UA)))
out={}
for f in FILES:
    d=api(dict(action='query',titles='File:'+f,prop='imageinfo',iiprop='url|extmetadata|sha1',iiextmetadatafilter='LicenseShortName|License|Artist|Credit|ImageDescription|UsageTerms'))
    p=list(d['query']['pages'].values())[0]; ii=p['imageinfo'][0]; m={k:re.sub('<[^>]+>','',str(v.get('value',''))).strip() for k,v in ii['extmetadata'].items()}
    lic=m.get('LicenseShortName','')
    ok = lic.upper() in ('CC0','CC0 1.0','PUBLIC DOMAIN DEDICATION (CC0)') or m.get('License','').lower()=='cc0'
    local=re.sub('[^A-Za-z0-9.]+','_',f)
    if ok and not os.path.exists(local):
        data=urllib.request.urlopen(urllib.request.Request(ii['url'],headers=UA)).read(); open(local,'wb').write(data)
    out[local]=dict(title='File:'+f,page=ii['descriptionurl'],url=ii['url'].split('?')[0],license=lic,license_code=m.get('License'),artist=m.get('Artist'),credit=m.get('Credit'),description=m.get('ImageDescription','')[:300],sha1=ii.get('sha1'),ok=ok)
    print(('OK  ' if ok else 'SKIP'),local,lic,'|',m.get('Artist'),'|',m.get('Credit','')[:80])
json.dump(out,open('SOURCES.json','w'),indent=1)

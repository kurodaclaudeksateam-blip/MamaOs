import base64, re, sys, os
root = sys.argv[1]; base = sys.argv[2]
t = open(os.path.join(root,'web/template.html'), encoding='utf-8').read()
b64 = lambda p: base64.b64encode(open(p,'rb').read()).decode()
t = t.replace('{{logo}}', 'data:image/svg+xml;base64,' + b64(os.path.join(root,'web/logo.svg')))
t = t.replace('{{apk_full}}', base + '/apk/MamaOS-Pro-0.3.0.apk').replace('{{apk_test}}', base + '/apk/MamaOS-Basic-0.3.0.apk')
t = re.sub(r'\{\{img:([\w-]+)\}\}', lambda m: 'data:image/webp;base64,' + b64(os.path.join(root,'web/img', m.group(1)+'.webp')), t)
t = t.replace('{{relay_url}}','https://hzczkctotjlqengreyko.supabase.co').replace('{{pub_key}}','sb_publishable_Vspqc1itfxVpBhdPvSD0Pw_nhFD1QJu')
assert '{{' not in t
open(os.path.join(root,'web/index.html'),'w',encoding='utf-8').write(t)
print(len(t))

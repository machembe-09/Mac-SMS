# Seva ya bandia: foleni ya SMS kwenye kumbukumbu. GET /hali huonyesha hali.
import http.server,json,re,urllib.parse as U
Q={}
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a):pass
    def out(s,o,c=200):
        b=json.dumps(o).encode();s.send_response(c);s.send_header('Content-Length',str(len(b)));s.end_headers();s.wfile.write(b)
    def body(s):return json.loads(s.rfile.read(int(s.headers.get('Content-Length') or 0)) or 'null')
    def do_GET(s):
        if s.path=='/hali':return s.out(Q)
        if 'status=eq.pending' in s.path:return s.out([dict(id=k,to_num=v['to'],body=v['b'],exp=v.get('exp')) for k,v in Q.items() if v['status']=='pending'])
        s.out([])
    def do_POST(s):
        b=s.body()
        if s.path=='/weka':Q[b['id']]=dict(b,status='pending',hist=[]);return s.out(1)
        if 'token' in s.path:return s.out(dict(access_token='x'))
        s.out([] if 'rpc' in s.path else {})
    def do_PATCH(s):
        b=s.body();i=re.search(r'id=eq\.([\w-]+)',s.path)[1];r=Q.get(i)
        if not r or ('status=eq.pending' in s.path and r['status']!='pending'):return s.out([])
        r.update(b);r['hist'].append(b);s.out([dict(id=i)])
http.server.ThreadingHTTPServer(('0.0.0.0',8900),H).serve_forever()

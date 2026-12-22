# Compare EvoScan pull logs with the ROM maps of 21000011. Lookup rules verified in the Ghidra emulator 2026-12-23.
import csv,glob,bisect,os,collections
HERE=os.path.dirname(os.path.abspath(__file__))
h=open(os.path.join(HERE,'roms/RVR_1998_x3 4g63t 21000011 md352553.hex'),'rb').read()
if h[:1]==b':': raise SystemExit('intel hex')
b=lambda a:h[a-0x10000]; w=lambda a:(b(a)<<8)|b(a+1)
def axis(data,n,x):
    v=[w(data+2*i) for i in range(n)]
    i=max(0,min(bisect.bisect_right(v,x)-1,n-2)); f=min(max((x-v[i])/(v[i+1]-v[i]),0),1); return i,f
def m3(data,rpm,load,ry,ly,nx,ny,off,signed=False):
    i,fx=axis(ry,nx,rpm*256/1000); j,fy=axis(ly,ny,load*32/10)
    def c(x,y):
        v=(b(data+y*nx+x)+off)&255; v=(v-off)&255 if signed else v
        return v-256 if signed and v>127 else v
    t=c(i,j)*(1-fx)+c(i+1,j)*fx; u=c(i,j+1)*(1-fx)+c(i+1,j+1)*fx; return t*(1-fy)+u*fy
rows=[]
for f in sorted(glob.glob(os.path.join(HERE,'ecu logs','new*','*.csv'))):
    for r in csv.DictReader(open(f,errors='ignore')):
        try: d={k:float(r[k]) for k in ('RPM','TPS','ECULoad','TimingAdv','InjPulseWidth','KnockSum')}
        except: continue
        for k in ('AFRMAP','OctaneFlag','Battery','O2Sensor','CoolantTempScaled','AirTemp'):
            try: d[k]=float(r[k])
            except: d[k]=None
        d['f']=f.split('/')[-1][14:30]; rows.append(d)
wot=[d for d in rows if d['TPS']>70 and d['RPM']>=2500]

def med(v):
    v=sorted(x for x in v if x is not None); return v[len(v)//2] if v else float('nan')
fuel=lambda d:14.7*128/m3(0x118bb,d['RPM'],d['ECULoad'],0x2d2b0,0x2d308,14,18,0)
ign=lambda d:m3(0x11f7b,d['RPM'],d['ECULoad'],0x2d332,0x2d382,18,19,20,True)
e=[abs(d['AFRMAP']-fuel(d)) for d in wot if d['AFRMAP'] is not None]
print('AFR target vs High Octane Fuel Map: median abs %.2f AFR (n=%d)'%(med(e),len(e)))
print('timing below High Octane Ignition Map 1, by knock sum (WOT):')
g=collections.defaultdict(list)
for d in wot:
    if d['TPS']>85 and d['RPM']>=3000: g[min(int(d['KnockSum']//3)*3,15)].append(d['TimingAdv']-ign(d))
for k in sorted(g): print('  knock %2d-%2d: %5.1f deg (n=%d)'%(k,k+2,med(g[k]),len(g[k])))
print('by rpm (WOT): load, injector duty %, O2 V, knock sum')
for lo in range(2500,6500,500):
    s=[d for d in wot if d['TPS']>85 and lo<=d['RPM']<lo+500]
    if s: print('  %4d n=%3d load %3.0f duty %3.0f O2 %.2f knock %2.0f'%(lo,len(s),med([d['ECULoad'] for d in s]),med([d['InjPulseWidth']*d['RPM']/1200 for d in s]),med([d['O2Sensor'] for d in s]),med([d['KnockSum'] for d in s])))

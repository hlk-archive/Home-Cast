// Home Cast 1.9.1. Compile with .NET Framework 4, no third-party dependencies.
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Threading;
using System.Windows.Forms;
using System.Runtime.InteropServices;

class HomeCast : Form {
    [DllImport("user32.dll")] static extern bool SetProcessDPIAware();
    readonly TextBox host = new TextBox(), code = new TextBox();
    readonly Button share = new Button();
    readonly Label state = new Label();
    TcpClient active;
    bool zh = System.Globalization.CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "zh";
    string T(string a, string b) { return zh ? a : b; }
    HomeCast() {
        Text="Home Cast 1.9.1";
        Font=new Font("Segoe UI",11);
        ClientSize=new Size(530,260);
        MaximizeBox=false;
        FormBorderStyle=FormBorderStyle.FixedDialog;
        StartPosition=FormStartPosition.CenterScreen;
        var prompt=new Label();
        prompt.Text=T("输入电视上的 IP 地址和六位连接码","Enter the TV IP address and six-digit code");
        prompt.SetBounds(22,15,490,30);
        host.SetBounds(22,50,280,35);
        code.SetBounds(318,50,188,35);
        code.MaxLength=6;
        code.UseSystemPasswordChar=true;
        share.SetBounds(22,100,484,54);
        share.Text=T("开始共享整个主屏幕","Share entire primary screen");
        share.Click+=Toggle;
        state.SetBounds(22,172,484,82);
        state.Text=T("仅限可信局域网。画面未加密，不传声音。请先关闭敏感窗口。关闭本窗口会停止共享。","Trusted LAN only. Video is unencrypted, with no sound. Close sensitive windows first. Close this window to stop.");
        Controls.AddRange(new Control[]{prompt,host,code,share,state});
        FormClosing+=delegate { Stop(); };
    }
    void Stop() {
        var old=active;
        active=null;
        if(old!=null) old.Close();
        share.Text=T("开始共享整个主屏幕","Share entire primary screen");
        Text="Home Cast 1.9.1";
        code.Clear();
        host.Enabled=code.Enabled=true;
        state.Text=T("共享已停止。","Sharing stopped.");
    }
    void Toggle(object sender,EventArgs e) {
        if(active!=null) { Stop(); return; }
        IPAddress address;
        string pin=code.Text;
        if(!IPAddress.TryParse(host.Text.Trim(),out address) || address.AddressFamily!=AddressFamily.InterNetwork ||
            !System.Text.RegularExpressions.Regex.IsMatch(pin,"^[0-9]{6}$")) {
            state.Text=T("请检查电视 IP 和连接码。","Check the TV IP and code.");return;
        }
        byte[] ip=address.GetAddressBytes();
        if(!(ip[0]==10 || (ip[0]==172 && ip[1]>=16 && ip[1]<=31) || (ip[0]==192 && ip[1]==168))) {
            state.Text=T("仅支持局域网私有地址。","Only private LAN addresses are supported.");return;
        }
        var client=new TcpClient();
        active=client;
        code.Clear();
        host.Enabled=code.Enabled=false;
        share.Text=T("停止共享","Stop sharing");
        state.Text=T("连接中，请在电视上确认。","Connecting. Approve on the TV.");
        var bounds=Screen.PrimaryScreen.Bounds;
        var worker=new Thread(new ThreadStart(delegate { Send(client,address,pin,bounds); }));
        worker.IsBackground=true;
        worker.Start();
    }
    void UpdateUI(TcpClient client, Action fn) {
        try { BeginInvoke(new Action(delegate { if(active==client) fn(); })); }
        catch(InvalidOperationException) {}
    }
    void Send(TcpClient client, IPAddress ip,string pin,Rectangle bounds) {
        string message=T("连接已结束，请检查电视地址和连接码。","Disconnected. Check the address and code.");
        try {
            client.NoDelay=true;
            client.SendTimeout=5000;
            client.ReceiveTimeout=30000;
            client.Connect(ip,7250);
            using(var stream=client.GetStream()) {
                var intro=System.Text.Encoding.ASCII.GetBytes("HCJ1"+pin);
                stream.Write(intro,0,intro.Length);
                if(stream.ReadByte()!=1) return;
                client.ReceiveTimeout=6000;
                UpdateUI(client,delegate {
                    Text=T("正在共享主屏幕","Sharing primary screen")+" - Home Cast";
                    state.Text=T("正在共享整个主屏幕至 ","Sharing entire primary screen with ")+ip;
                });
                double scale=Math.Min(1,Math.Min(1280.0/bounds.Width,720.0/bounds.Height));
                using(var full=new Bitmap(bounds.Width,bounds.Height,PixelFormat.Format24bppRgb))
                using(var frame=new Bitmap((int)(bounds.Width*scale),(int)(bounds.Height*scale),PixelFormat.Format24bppRgb))
                using(var capture=Graphics.FromImage(full))
                using(var resize=Graphics.FromImage(frame))
                using(var buf=new MemoryStream()) {
                    while(client.Connected) {
                        var clock=System.Diagnostics.Stopwatch.StartNew();
                        capture.CopyFromScreen(bounds.Location,Point.Empty,bounds.Size);
                        resize.DrawImage(full,0,0,frame.Width,frame.Height);
                        buf.SetLength(0);
                        frame.Save(buf,ImageFormat.Jpeg);
                        var n=BitConverter.GetBytes(IPAddress.HostToNetworkOrder((int)buf.Length));
                        stream.Write(n,0,n.Length);
                        stream.Write(buf.GetBuffer(),0,(int)buf.Length);
                        if(stream.ReadByte()!=1) break;
                        Thread.Sleep(Math.Max(0,80-(int)clock.ElapsedMilliseconds));
                    }
                }
            }
        } catch(Exception ex) { message+=" "+ex.Message; }
        finally {
            client.Close();
            UpdateUI(client,delegate { Stop();state.Text=message; });
        }
    }
    [STAThread] static void Main() {
        SetProcessDPIAware();
        Application.EnableVisualStyles();
        Application.Run(new HomeCast());
    }
}

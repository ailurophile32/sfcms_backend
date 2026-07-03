<%@ WebHandler Language="C#" Class="SfjzSsoCheck" %>

using System;
using System.Security.Cryptography;
using System.Text;
using System.Web;
using System.Web.Configuration;

public class SfjzSsoCheck : IHttpHandler
{
    public void ProcessRequest(HttpContext context)
    {
        string returnUrl = context.Request.QueryString["returnUrl"];
        if (String.IsNullOrWhiteSpace(returnUrl))
        {
            context.Response.StatusCode = 400;
            context.Response.Write("missing returnUrl");
            return;
        }

        string user = "";
        if (context.User != null && context.User.Identity != null)
        {
            user = context.User.Identity.Name;
        }
        if (String.IsNullOrWhiteSpace(user))
        {
            user = context.Request.ServerVariables["LOGON_USER"];
        }
        if (String.IsNullOrWhiteSpace(user))
        {
            context.Response.StatusCode = 401;
            context.Response.Write("missing Windows user");
            return;
        }

        string secret = WebConfigurationManager.AppSettings["TicketSecret"];
        if (String.IsNullOrWhiteSpace(secret))
        {
            context.Response.StatusCode = 500;
            context.Response.Write("missing TicketSecret");
            return;
        }

        string payload = Base64Url(Encoding.UTF8.GetBytes(user + "|" + UnixSeconds()));
        string ticket = payload + "." + Sign(payload, secret);
        string separator = returnUrl.Contains("?") ? "&" : "?";
        context.Response.Redirect(returnUrl + separator + "ticket=" + HttpUtility.UrlEncode(ticket), false);
        context.ApplicationInstance.CompleteRequest();
    }

    public bool IsReusable
    {
        get { return false; }
    }

    private static long UnixSeconds()
    {
        return (long)(DateTime.UtcNow - new DateTime(1970, 1, 1)).TotalSeconds;
    }

    private static string Sign(string payload, string secret)
    {
        using (var hmac = new HMACSHA256(Encoding.UTF8.GetBytes(secret)))
        {
            return Base64Url(hmac.ComputeHash(Encoding.UTF8.GetBytes(payload)));
        }
    }

    private static string Base64Url(byte[] bytes)
    {
        return Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    }
}

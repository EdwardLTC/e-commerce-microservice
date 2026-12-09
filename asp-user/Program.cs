using System.Reflection;
using asp_user.Contexts;
using asp_user.Extensions;
using asp_user.Interceptors;
using Microsoft.AspNetCore.Server.Kestrel.Core;
using Microsoft.EntityFrameworkCore;

WebApplicationBuilder builder = WebApplication.CreateBuilder(args);

builder.Configuration
	.AddJsonFile("appsettings.json", false, true)
	.AddJsonFile($"appsettings.{builder.Environment.EnvironmentName}.json", true)
	.AddEnvironmentVariables();

builder.WebHost.ConfigureKestrel(options => { options.ListenAnyIP(5232, o => o.Protocols = HttpProtocols.Http2); });

builder.Logging.ClearProviders();
builder.Logging.AddConsole();
builder.Services.AddOpenApi();
builder.Services.AddEndpointsApiExplorer();

builder.Services.AddGrpc(options =>
{
	options.MaxReceiveMessageSize = 50 * 1024 * 1024; // 50MB
	options.MaxSendMessageSize = 50 * 1024 * 1024;    // 50MB
	options.Interceptors.Add<ValidationInterceptor>();
});

builder.Services.AddScoped<ValidationInterceptor>();

builder.Services.AddDbContext<AppDbContext>(options =>
{
	string? connectionString = builder.Configuration.GetConnectionString("DefaultConnection");
	if (string.IsNullOrWhiteSpace(connectionString))
	{
		throw new InvalidOperationException("ConnectionStrings:DefaultConnection must be provided via configuration or environment variables.");
	}

	options.UseNpgsql(connectionString,
		npgsqlOptions => npgsqlOptions.MigrationsHistoryTable("__EFMigrationsHistory", "users"));
});

builder.Services.AddGrpcServices();
builder.Services.AddAttributedValidators(Assembly.GetExecutingAssembly());

WebApplication app = builder.Build();

using (IServiceScope scope = app.Services.CreateScope())
{
	AppDbContext db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
	for (int attempt = 1; ; attempt++)
	{
		try
		{
			db.Database.Migrate();
			break;
		}
		catch when (attempt < 10)
		{
			Thread.Sleep(2000);
		}
	}
}

if (app.Environment.IsDevelopment()) app.MapOpenApi();

app.MapGrpcServices();

app.Run();

using asp_wallet.Consumers;
using asp_wallet.Contexts;
using asp_wallet.Extensions;
using asp_wallet.Kafka;
using asp_wallet.Outbox;
using asp_wallet.Services;
using Confluent.Kafka;
using Microsoft.AspNetCore.Server.Kestrel.Core;
using Microsoft.EntityFrameworkCore;

WebApplicationBuilder builder = WebApplication.CreateBuilder(args);

builder.Configuration
	.AddJsonFile("appsettings.json", false, true)
	.AddJsonFile($"appsettings.{builder.Environment.EnvironmentName}.json", true)
	.AddEnvironmentVariables();

builder.WebHost.ConfigureKestrel(options => { options.ListenAnyIP(5233, o => o.Protocols = HttpProtocols.Http2); });

builder.Logging.ClearProviders();
builder.Logging.AddConsole();
builder.Services.AddOpenApi();
builder.Services.AddEndpointsApiExplorer();

builder.Services.Configure<ProducerConfig>(builder.Configuration.GetSection("Kafka:Producer"));
builder.Services.Configure<ConsumerConfig>(builder.Configuration.GetSection("Kafka:Consumer"));
builder.Services.Configure<OutboxOptions>(builder.Configuration.GetSection("Outbox"));

builder.Services.AddScoped<WalletsService>();
builder.Services.AddSingleton<WalletConsumer>();
builder.Services.AddSingleton<KafkaProducerService>();
builder.Services.AddSingleton<KafkaAttributeConsumer>();

builder.Services.AddScoped<OutboxDispatchService>();
builder.Services.AddHostedService<BackgroundServiceRunner>();
builder.Services.AddHostedService<OutboxDispatcher>();

builder.Services.AddGrpc(options =>
{
	options.MaxReceiveMessageSize = 50 * 1024 * 1024;
	options.MaxSendMessageSize = 50 * 1024 * 1024;
});

builder.Services.AddDbContext<WalletDbContext>(options =>
{
	string? connectionString = builder.Configuration.GetConnectionString("DefaultConnection");
	if (string.IsNullOrWhiteSpace(connectionString))
	{
		throw new InvalidOperationException("ConnectionStrings:DefaultConnection must be provided via configuration or environment variables.");
	}

	options.UseNpgsql(connectionString,
		npgsqlOptions => npgsqlOptions.MigrationsHistoryTable("__EFMigrationsHistory", "wallets"));
});

WebApplication app = builder.Build();

KafkaProducerService kafkaProducer = app.Services.GetRequiredService<KafkaProducerService>();
await kafkaProducer.EnsureTopicsExistAsync();

using (IServiceScope scope = app.Services.CreateScope())
{
	WalletDbContext db = scope.ServiceProvider.GetRequiredService<WalletDbContext>();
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

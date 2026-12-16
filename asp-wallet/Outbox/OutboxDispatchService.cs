using asp_wallet.Contexts;
using asp_wallet.Kafka;
using asp_wallet.Models;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Options;

namespace asp_wallet.Outbox;

public sealed class OutboxOptions
{
	public bool PollingEnabled { get; set; } = false;
	public int BatchSize { get; set; } = 20;
	public int PollIntervalSeconds { get; set; } = 2;
	public int RetryBackoffSeconds { get; set; } = 10;
	public int MaxAttempts { get; set; } = 10;

	public TimeSpan PollInterval => TimeSpan.FromSeconds(Math.Max(1, PollIntervalSeconds));
	public TimeSpan RetryBackoff => TimeSpan.FromSeconds(Math.Max(1, RetryBackoffSeconds));
}

public sealed class OutboxDispatchService(
	WalletDbContext dbContext,
	KafkaProducerService producer,
	IOptions<OutboxOptions> options,
	ILogger<OutboxDispatchService> logger)
{
	public async Task<int> DispatchBatchAsync(CancellationToken stoppingToken)
	{
		DateTime retryCutoff = DateTime.UtcNow - options.Value.RetryBackoff;

		List<OutboxMessage> messages = await dbContext.OutboxMessages
			.Where(m => m.Status == OutboxStatus.Pending ||
			            (m.Status == OutboxStatus.Failed && m.Attempts < options.Value.MaxAttempts &&
			             m.UpdatedAt <= retryCutoff))
			.OrderBy(m => m.CreatedAt)
			.Take(options.Value.BatchSize)
			.ToListAsync(stoppingToken);

		if (messages.Count == 0) return 0;

		foreach (OutboxMessage message in messages)
		{
			message.Attempts += 1;
			try
			{
				await producer.ProduceBytesAsync(message.Topic, message.Key, message.Payload);
				message.Status = OutboxStatus.Sent;
				message.LastError = null;
			}
			catch (Exception ex)
			{
				message.Status = OutboxStatus.Failed;
				message.LastError = ex.Message;
				logger.LogError(ex, "Outbox publish failed for {OutboxId} on {Topic}", message.Id, message.Topic);
			}
		}

		await dbContext.SaveChangesAsync(stoppingToken);
		return messages.Count;
	}
}

public sealed class OutboxDispatcher(
	IServiceScopeFactory scopeFactory,
	IOptions<OutboxOptions> options,
	ILogger<OutboxDispatcher> logger) : BackgroundService
{
	protected override async Task ExecuteAsync(CancellationToken stoppingToken)
	{
		if (!options.Value.PollingEnabled)
		{
			logger.LogInformation("Outbox polling dispatcher disabled (Debezium CDC mode)");
			return;
		}

		while (!stoppingToken.IsCancellationRequested)
		{
			try
			{
				using IServiceScope scope = scopeFactory.CreateScope();
				OutboxDispatchService dispatcher = scope.ServiceProvider.GetRequiredService<OutboxDispatchService>();
				int processed = await dispatcher.DispatchBatchAsync(stoppingToken);
				if (processed > 0) continue;
			}
			catch (OperationCanceledException)
			{
				break;
			}
			catch (Exception ex)
			{
				logger.LogError(ex, "Outbox dispatcher loop failed");
			}

			await Task.Delay(options.Value.PollInterval, stoppingToken);
		}
	}
}

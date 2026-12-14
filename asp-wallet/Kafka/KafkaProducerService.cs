using Avro.IO;
using Avro.Specific;
using Confluent.Kafka;
using Confluent.Kafka.Admin;
using Microsoft.Extensions.Options;

namespace asp_wallet.Kafka;

public static class AvroMessageSerializer
{
	public static byte[] Serialize<T>(T record) where T : ISpecificRecord
	{
		using MemoryStream ms = new();
		BinaryEncoder encoder = new(ms);
		SpecificDatumWriter<T> writer = new(record.Schema);
		writer.Write(record, encoder);
		return ms.ToArray();
	}
}

public class KafkaProducerService(
	IOptions<ProducerConfig> config,
	ILogger<KafkaProducerService> logger) : IDisposable
{
	static readonly string[] Topics = ["payment.success", "payment.fail"];

	readonly IProducer<string, byte[]> _producer = new ProducerBuilder<string, byte[]>(config.Value)
		.SetValueSerializer(Serializers.ByteArray)
		.Build();

	public async Task EnsureTopicsExistAsync()
	{
		using IAdminClient admin = new AdminClientBuilder(new AdminClientConfig
		{
			BootstrapServers = config.Value.BootstrapServers
		}).Build();

		try
		{
			await admin.CreateTopicsAsync(Topics.Select(topic => new TopicSpecification
			{
				Name = topic,
				NumPartitions = 3,
				ReplicationFactor = 1
			}));
		}
		catch (CreateTopicsException exception) when (
			exception.Results.Any() &&
			exception.Results.All(result => result.Error.Code is ErrorCode.NoError or ErrorCode.TopicAlreadyExists))
		{
			logger.LogInformation("Kafka topics already exist: {Topics}", string.Join(", ", Topics));
			return;
		}

		logger.LogInformation("Kafka topics ensured: {Topics}", string.Join(", ", Topics));
	}

	public async Task ProduceBytesAsync(string topic, string key, byte[] payload)
	{
		Message<string, byte[]> msg = new()
		{
			Key = key,
			Value = payload
		};

		await _producer.ProduceAsync(topic, msg);
	}

	public void Dispose()
	{
		_producer.Flush(TimeSpan.FromSeconds(5));
		_producer.Dispose();
	}
}

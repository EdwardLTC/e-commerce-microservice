using Avro.IO;
using Avro.Specific;
using Confluent.Kafka;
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

public class KafkaProducerService(IOptions<ProducerConfig> config) : IDisposable
{
	readonly IProducer<string, byte[]> _producer = new ProducerBuilder<string, byte[]>(config.Value)
		.SetValueSerializer(Serializers.ByteArray)
		.Build();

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

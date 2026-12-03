using System.Reflection;
using asp_wallet.Attributes;
using Avro.IO;
using Avro.Specific;
using Confluent.Kafka;
using Microsoft.Extensions.Options;

namespace asp_wallet.Kafka;

public class KafkaAttributeConsumer(
	IOptions<ConsumerConfig> config,
	ILogger<KafkaAttributeConsumer> logger,
	IServiceProvider serviceProvider)
{
	readonly IConsumer<string, byte[]> _consumer =
		new ConsumerBuilder<string, byte[]>(config.Value)
			.SetValueDeserializer(Deserializers.ByteArray)
			.Build();

	public void StartConsuming(CancellationToken cancellationToken)
	{
		List<KafkaHandlerInfo> handlers = FindKafkaHandlers().ToList();

		List<string> topics = handlers.Select(h => h.Topic).Distinct().ToList();
		if (topics.Count == 0)
		{
			logger.LogWarning("No KafkaTopic handlers found to subscribe.");
			return;
		}
		_consumer.Subscribe(topics);

		logger.LogInformation("Subscribed to topics: {Topics}", string.Join(", ", topics));

		while (!cancellationToken.IsCancellationRequested)
		{
			try
			{
				ConsumeResult<string, byte[]>? cr = _consumer.Consume(cancellationToken);
				KafkaHandlerInfo? handler = handlers.FirstOrDefault(h => h.Topic == cr.Topic);

				if (handler == null)
				{
					logger.LogWarning("No handler for topic {Topic}", cr.Topic);
					continue;
				}

				object record = DeserializeAvro(cr.Message.Value, handler.MessageType);
				handler.InvokeAsync(serviceProvider, record, _consumer, cr).GetAwaiter().GetResult();
			}
			catch (OperationCanceledException)
			{
				break;
			}
			catch (ConsumeException ex)
			{
				logger.LogError(ex, "Consume error: {Reason}", ex.Error.Reason);
			}
			catch (Exception ex)
			{
				logger.LogError(ex, "Kafka handler execution failed");
			}
		}
	}

	static object DeserializeAvro(byte[] data, Type messageType)
	{
		using MemoryStream ms = new(data);
		BinaryDecoder decoder = new(ms);
		ISpecificRecord instance = (ISpecificRecord)Activator.CreateInstance(messageType)!;
		SpecificDatumReader<ISpecificRecord> reader = new(instance.Schema, instance.Schema);
		return reader.Read(instance, decoder);
	}

	static IEnumerable<KafkaHandlerInfo> FindKafkaHandlers()
	{
		return from type in Assembly.GetExecutingAssembly().GetTypes()
			from method in type.GetMethods()
			let attr = method.GetCustomAttribute<KafkaTopicAttribute>()
			where attr != null
			select new KafkaHandlerInfo(type, method, attr.Topic, attr.MessageType!);
	}

	record KafkaHandlerInfo(Type DeclaringType, MethodInfo Method, string Topic, Type MessageType)
	{
		public async Task InvokeAsync(IServiceProvider sp, object message, IConsumer<string, byte[]> consumer, ConsumeResult<string, byte[]> cr)
		{
			object instance = sp.GetService(DeclaringType) ?? Activator.CreateInstance(DeclaringType)!;
			ParameterInfo[] parameters = Method.GetParameters();

			object?[] args = parameters.Length switch
			{
				1 => [message],
				2 => [message, consumer],
				3 => [message, consumer, cr],
				_ => throw new InvalidOperationException($"Unsupported parameter count in {Method.Name}")
			};

			object? result = Method.Invoke(instance, args);
			if (result is Task task) await task;
		}
	}
}

public class BackgroundServiceRunner(KafkaAttributeConsumer consumer) : BackgroundService
{
	protected override Task ExecuteAsync(CancellationToken stoppingToken)
	{
		return Task.Run(() => consumer.StartConsuming(stoppingToken), stoppingToken);
	}
}

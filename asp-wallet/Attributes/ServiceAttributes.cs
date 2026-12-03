namespace asp_wallet.Attributes;

[AttributeUsage(AttributeTargets.Class, Inherited = false)]
public sealed class GrpcServiceAttribute : Attribute;

[AttributeUsage(AttributeTargets.Method, AllowMultiple = true)]
public sealed class KafkaTopicAttribute(string topic, Type? messageType = null) : Attribute
{
	public string Topic { get; } = topic;
	public Type? MessageType { get; } = messageType;
}

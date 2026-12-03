using System.Reflection;
using asp_wallet.Attributes;

namespace asp_wallet.Extensions;

public static class GrpcServiceRegistrationExtensions
{
	public static void MapGrpcServices(this WebApplication app)
	{
		IEnumerable<Type> grpcServiceTypes = Assembly.GetExecutingAssembly()
			.GetTypes()
			.Where(t => t is { IsClass: true, IsAbstract: false } && t.GetCustomAttribute<GrpcServiceAttribute>() != null);

		MethodInfo? mapMethod = typeof(GrpcEndpointRouteBuilderExtensions)
			.GetMethods(BindingFlags.Public | BindingFlags.Static)
			.FirstOrDefault(m => m.Name == nameof(GrpcEndpointRouteBuilderExtensions.MapGrpcService) && m.IsGenericMethod);

		if (mapMethod == null) return;

		foreach (Type serviceType in grpcServiceTypes)
		{
			MethodInfo genericMethod = mapMethod.MakeGenericMethod(serviceType);
			genericMethod.Invoke(null, [app]);
		}
	}
}

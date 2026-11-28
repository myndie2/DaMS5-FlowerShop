import { Redirect } from "expo-router";
import { OrdersScreen } from "../../features/orders/OrdersScreen";
import { useMobileAuth } from "../../features/auth/MobileAuth";
export default function Orders() { return useMobileAuth().authenticated ? <OrdersScreen /> : <Redirect href="/(tabs)" />; }

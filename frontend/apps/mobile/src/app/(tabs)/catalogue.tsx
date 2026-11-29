import { Redirect } from "expo-router";
import { CatalogueScreen } from "../../features/catalogue/CatalogueScreen";
import { useMobileAuth } from "../../features/auth/MobileAuth";
export default function Catalogue() {
  const { authenticated } = useMobileAuth();
  return authenticated ? <CatalogueScreen /> : <Redirect href="/(tabs)" />;
}

type PlantArtProps = { kind?: "plant" | "flowers" | "pots" };
/** Illustration originale SVG, sans image ou requête tierce. */
export function PlantArt({ kind = "plant" }: PlantArtProps) {
  return (
    <svg viewBox="0 0 480 480" aria-hidden="true" focusable="false">
      <circle cx="240" cy="224" r="180" fill="#e0e7d9" />
      <ellipse cx="244" cy="423" rx="150" ry="14" fill="#d2d9ca" />
      {kind === "plant" && (
        <>
          <path
            d="M236 323 Q228 210 269 89 M240 305 Q298 214 326 173 M234 277 Q187 197 150 159"
            fill="none"
            stroke="#476348"
            strokeWidth="7"
          />
          <path d="M256 162 Q186 135 213 76 Q281 72 256 162" fill="#426a48" />
          <path d="M256 162 Q320 145 294 84 Q244 93 256 162" fill="#78916d" />
          <path d="M241 241 Q164 227 175 163 Q249 166 241 241" fill="#68865e" />
          <path d="M250 262 Q327 261 341 196 Q268 187 250 262" fill="#395d43" />
          <path d="M202 242 Q134 224 133 165 Q194 163 202 242" fill="#91a17b" />
          <path d="M237 306 Q165 302 162 248 Q224 241 237 306" fill="#50764f" />
          <path
            d="M182 318 L299 318 L281 416 Q240 433 199 416 Z"
            fill="#bd795b"
          />
          <path d="M183 318 H298 V336 H183 Z" fill="#d39a79" />
        </>
      )}
      {kind === "flowers" && (
        <>
          <path
            d="M230 343 L190 137 M247 344 L292 150 M241 347 L241 104"
            stroke="#54775b"
            strokeWidth="6"
          />
          <path
            d="M214 266 Q153 215 174 197 Q232 220 214 266 M259 274 Q325 217 307 204 Q257 230 259 274"
            fill="#6d8a63"
          />
          <path
            d="M190 163 Q136 155 150 107 L173 124 L190 89 L211 124 L235 107 Q244 161 190 163"
            fill="#cb887e"
          />
          <path
            d="M292 177 Q246 169 252 126 L276 143 L292 106 L312 143 L336 126 Q340 176 292 177"
            fill="#d3a16a"
          />
          <path
            d="M241 131 Q198 121 202 77 L225 91 L241 59 L260 91 L281 77 Q285 128 241 131"
            fill="#a65d51"
          />
          <path
            d="M206 310 Q199 351 183 402 Q241 435 298 402 Q281 347 275 310 Z"
            fill="#eee7d6"
            stroke="#c7bda7"
            strokeWidth="2"
          />
        </>
      )}
      {kind === "pots" && (
        <>
          <path d="M116 245 H252 L234 410 Q183 430 134 410 Z" fill="#bd795b" />
          <path d="M108 239 H260 V266 H108 Z" fill="#d39a79" />
          <path
            d="M267 314 H374 L356 412 Q320 428 282 412 Z"
            fill="#eee7d6"
            stroke="#c7bda7"
            strokeWidth="2"
          />
          <ellipse cx="320" cy="313" rx="54" ry="10" fill="#d6cdbb" />
          <path
            d="M179 238 L179 170 M179 200 Q137 170 145 140 Q184 143 179 200 M179 179 Q220 154 218 124 Q179 129 179 179"
            fill="#63805b"
            stroke="#63805b"
            strokeWidth="5"
          />
        </>
      )}
    </svg>
  );
}
